import { useState } from "react";

export default function OptimizedImage(props) {
  // A refreshed signature or replacement asset starts a new, bounded attempt.
  return (
    <ImageAttempt
      key={JSON.stringify([props.src, props.sources, props.delivery, props.maxWidth])}
      {...props}
    />
  );
}

function ImageAttempt({
  sources = {},
  delivery,
  maxWidth = Infinity,
  src,
  alt,
  width = 640,
  height = 480,
  sizes = "(max-width: 640px) 100vw, 360px",
  priority = false,
  className = "",
  onError,
  placeholder,
}) {
  const [attempt, setAttempt] = useState("responsive");
  const entries = Object.entries(delivery?.webp ?? sources ?? {}).filter(
    ([w, value]) =>
      Number.isInteger(Number(w)) &&
      Number(w) > 0 &&
      Number(w) <= maxWidth &&
      typeof value === "string" &&
      value.length,
  );
  // Older API responses only provided a mixed sources map.
  const jpeg = delivery
    ? delivery.jpeg
    : entries.find(([, value]) => value.includes(",f_jpg,"))?.[1];
  const responsive = attempt === "responsive";
  const url = responsive ? (delivery ? entries[0]?.[1] || jpeg : src || entries[0]?.[1]) : jpeg;
  if (!url || attempt === "failed")
    return (
      placeholder ?? (
        <span
          role="img"
          aria-label={alt + " unavailable"}
          className={"inline-grid place-items-center bg-stone-100 text-stone-600 " + className}
          style={{ aspectRatio: width + "/" + height }}
        >
          Photo unavailable
        </span>
      )
    );
  return (
    <img
      key={attempt}
      src={url}
      srcSet={
        responsive && entries.length
          ? entries.map(([w, value]) => value + " " + w + "w").join(", ")
          : undefined
      }
      sizes={responsive && entries.length ? sizes : undefined}
      width={width}
      height={height}
      alt={alt}
      className={className}
      loading={priority ? "eager" : "lazy"}
      fetchPriority={priority ? "high" : "auto"}
      decoding="async"
      referrerPolicy="no-referrer"
      onError={({ currentTarget }) => {
        // Never modify a signed URL. Drop srcSet entirely on the last attempt.
        const failed = currentTarget.currentSrc || currentTarget.src;
        if (responsive && jpeg && failed !== new URL(jpeg, document.baseURI).href) {
          setAttempt("jpeg");
          return;
        }
        setAttempt("failed");
        onError?.();
      }}
    />
  );
}
