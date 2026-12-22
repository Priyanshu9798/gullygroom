import { useEffect, useRef, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { request } from "@/lib/api/client";
import { Button } from "@/components/ui/button";
import OptimizedImage from "./OptimizedImage";
import { upload, validateFile } from "./upload";

function Preview({ file, alt }) {
  const [src, setSrc] = useState();
  useEffect(() => {
    const url = URL.createObjectURL(file);
    setSrc(url);
    return () => URL.revokeObjectURL(url);
  }, [file]);
  return (
    <img src={src} alt={alt} width="96" height="96" className="size-24 rounded-xl object-cover" />
  );
}
export function Existing({ item, title, review }) {
  const privatePhoto = item.kind === "AVATAR" || item.kind === "REVIEW";
  const query = useQuery({
    queryKey: review ? ["moderation-photo", review, item.id] : ["private-avatar", item.id],
    enabled: privatePhoto,
    gcTime: 0,
    retry: false,
    queryFn: ({ signal }) =>
      request(
        review
          ? "/reviews/queue/" + review + "/photos/" + item.id
          : "/media/" + item.id + "/avatar",
        { signal, blob: true, cache: "no-store" },
      ),
  });
  if (privatePhoto)
    return query.data ? (
      <Preview file={query.data} alt={title} />
    ) : (
      <p>{query.isError ? "Photo unavailable" : "Loading photo…"}</p>
    );
  return (
    <OptimizedImage
      sources={item.sources}
      delivery={item.delivery}
      sizes="104px"
      alt={title}
      className="size-24 rounded-xl object-cover"
    />
  );
}

export function MediaPanel({ label, children }) {
  const [open, setOpen] = useState(false);
  return (
    <details
      onToggle={(e) => setOpen(e.currentTarget.open)}
      className="my-3 rounded-xl border p-3 min-w-0"
    >
      <summary className="cursor-pointer font-semibold">{label}</summary>
      {open && children}
    </details>
  );
}
export default function MediaEditor({ title, kind, target, shop, readOnly = false }) {
  const client = useQueryClient();
  const params = { kind, target, ...(shop ? { shop } : {}) };
  const key = "/media?" + new URLSearchParams(params);
  const query = useQuery({
    queryKey: ["media", key],
    queryFn: ({ signal }) => request(key, { signal, cache: "no-store" }),
    retry: false,
    staleTime: 30000,
    gcTime: 0,
  });
  const [replacement, setReplacement] = useState(null);
  const [queue, setQueue] = useState([]);
  const [error, setError] = useState("");
  const [progress, setProgress] = useState(null);
  const controller = useRef(null);
  const input = useRef();
  const data = query.data;
  const many = kind === "GALLERY" || kind === "PORTFOLIO" || kind === "REVIEW";
  useEffect(() => () => controller.current?.abort(), []);
  if (query.isPending) return <p role="status">Loading {title}…</p>;
  if (query.isError)
    return (
      <p role="alert">
        {title} temporarily unavailable.{" "}
        <button type="button" onClick={() => query.refetch()}>
          Retry
        </button>
      </p>
    );
  if (!data?.enabled && !(data?.deliveryEnabled ?? (kind === "REVIEW" && data?.items?.length)))
    return (
      <p className="text-sm">
        {title} · Photo uploads unavailable. Uploads are disabled. Your other settings are
        unchanged.
      </p>
    );
  const items = data.items;
  const writable = !readOnly && data.enabled;
  async function select(files) {
    setError("");
    try {
      if (!files.length) return;
      if (files.length > (many && !replacement ? data.capacity - items.length : 1))
        throw Error("Too many photos for this collection.");
      const selected = [];
      for (const file of files) selected.push({ file, format: await validateFile(file, data) });
      setQueue(selected);
    } catch (e) {
      setQueue([]);
      setError(e.message);
    }
  }
  async function run(fn) {
    if (controller.current) return;
    const current = new AbortController();
    controller.current = current;
    setProgress(0);
    setError("");
    try {
      await fn(current.signal);
    } catch (e) {
      setError(
        current.signal.aborted
          ? "Upload cancelled. Check saved photos before retrying."
          : [
              e.message,
              /^PHOTO_[A-Z_]+$/.test(e.code) ? e.code : "",
              e.correlationId && /^[A-Za-z0-9._-]{1,64}$/.test(e.correlationId)
                ? "Reference " + e.correlationId
                : "",
            ]
              .filter(Boolean)
              .join(" "),
      );
    } finally {
      controller.current = null;
      setProgress(null);
      await Promise.all(
        [
          "media",
          "public-media",
          "shops",
          "public-reviews",
          ...(kind === "COVER" ? ["shop"] : []),
        ].map((k) => client.invalidateQueries({ queryKey: [k] })),
      );
    }
  }
  function save() {
    run(async (signal) => {
      for (const entry of queue) {
        signal.throwIfAborted();
        await upload(
          entry.file,
          entry.format,
          params,
          many ? replacement : items[0]?.id,
          setProgress,
          signal,
        );
        setReplacement(null);
        setQueue((q) => q.filter((x) => x !== entry));
      }
    });
  }
  function move(i, delta) {
    const ids = items.map((x) => x.id);
    [ids[i], ids[i + delta]] = [ids[i + delta], ids[i]];
    run(() => request("/media/order", { method: "PUT", body: JSON.stringify({ ...params, ids }) }));
  }
  return (
    <section aria-label={title} className="my-4 space-y-3 rounded-2xl border bg-card p-4 min-w-0">
      <h3 className="font-semibold">{title}</h3>
      {!data.enabled && (
        <p>Uploads are disabled. Existing photos can still be viewed or removed.</p>
      )}
      {data.deliveryEnabled === false && <p>Photo previews unavailable.</p>}
      <p className="text-sm">
        {kind === "AVATAR"
          ? "Visible only to you."
          : kind === "REVIEW"
            ? "Visible with your published review."
            : "Shown publicly when the salon is published."}{" "}
        JPEG, PNG or WebP · up to {(data.maxBytes / 1048576).toFixed(1)} MiB, {data.maxEdge}px per
        side, {data.maxPixels / 1000000} MP.
      </p>
      <fieldset disabled={progress !== null} className="min-w-0 space-y-3">
        {items.map((item, i) => (
          <div key={item.id} className="flex flex-wrap items-center gap-2">
            {many && writable && (
              <button
                type="button"
                onClick={() => {
                  setQueue([]);
                  setReplacement(item.id);
                  input.current.click();
                }}
              >
                Replace photo {i + 1}
              </button>
            )}
            {data.deliveryEnabled !== false && (
              <Existing item={item} title={title + " " + (i + 1)} />
            )}
            {many && writable && (
              <>
                <button
                  type="button"
                  disabled={i === 0}
                  aria-label={"Move photo " + (i + 1) + " earlier"}
                  onClick={() => move(i, -1)}
                >
                  ← Earlier
                </button>
                <button
                  type="button"
                  disabled={i === items.length - 1}
                  aria-label={"Move photo " + (i + 1) + " later"}
                  onClick={() => move(i, 1)}
                >
                  Later →
                </button>
              </>
            )}
            <Button
              type="button"
              variant="outline"
              onClick={() => {
                if (window.confirm("Remove this photo?"))
                  run(() => request("/media/" + item.id, { method: "DELETE" }));
              }}
            >
              Delete
            </Button>
          </div>
        ))}
        {replacement && (
          <p role="status">
            Replacing photo {items.findIndex((x) => x.id === replacement) + 1}.{" "}
            <button
              type="button"
              onClick={() => {
                setReplacement(null);
                setQueue([]);
              }}
            >
              Cancel replacement
            </button>
          </p>
        )}
        {writable && (
          <div
            className="rounded-xl border-2 border-dashed p-3 text-center"
            onDragOver={(e) => e.preventDefault()}
            onDrop={(e) => {
              e.preventDefault();
              if (!controller.current) select([...e.dataTransfer.files]);
            }}
          >
            <input
              hidden
              ref={input}
              type="file"
              aria-label={title + " files"}
              multiple={many && !replacement}
              accept="image/jpeg,image/png,image/webp"
              onChange={(e) => {
                select([...e.target.files]);
                e.target.value = "";
              }}
            />
            <Button type="button" variant="outline" onClick={() => input.current.click()}>
              {!many && items.length ? "Replace photo" : "Choose photos"}
            </Button>
            <p className="text-sm">Drop photos here or use your camera or gallery.</p>
          </div>
        )}
        {writable && !!queue.length && (
          <>
            <div className="flex gap-2 flex-wrap">
              {queue.map(({ file }, i) => (
                <Preview key={i} alt={"Preview " + (i + 1)} file={file} />
              ))}
            </div>
            <Button type="button" onClick={save}>
              {error ? "Retry upload" : "Upload " + queue.length}
            </Button>
            <button className="ml-3" type="button" onClick={() => setQueue([])}>
              Clear selection
            </button>
          </>
        )}
      </fieldset>
      {progress !== null && (
        <div role="status">
          <progress aria-label="Upload progress" value={progress} max="100" /> {progress}%{" "}
          {queue.length > 0 && (
            <button type="button" onClick={() => controller.current?.abort()}>
              Cancel upload
            </button>
          )}
        </div>
      )}
      {error && <p role="alert">{error}</p>}
    </section>
  );
}
