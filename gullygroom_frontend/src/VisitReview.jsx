import { Report, ResponseForm } from "./ReviewDiscussion";
import MediaEditor, { MediaPanel } from "@/features/media/MediaEditor";
import { apiBaseUrl } from "@/config/brand";
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { request } from "@/lib/api/client";

function Deadline({ at, label }) {
  if (!at) return null;
  return (
    <p>
      {label}{" "}
      <time dateTime={new Date(at).toISOString()}>
        {new Date(at).toLocaleString("en-IN", {
          timeZone: "Asia/Kolkata",
          dateStyle: "medium",
          timeStyle: "short",
        })}{" "}
        IST
      </time>
    </p>
  );
}

function Editor({ review, subject, save, busy }) {
  const [score, setScore] = useState(review?.rating ?? "");
  const [text, setText] = useState(review?.body ?? "");
  const [deleting, setDeleting] = useState(false);
  const title = subject === "BARBER" ? "Barber" : "Salon";
  const count = Array.from(text).length;
  const path = review && "/reviews/" + review.id + "?revision=" + review.revision;
  return (
    <fieldset disabled={busy} className="my-3 grid gap-2 rounded-xl border p-3">
      <legend>{title} rating</legend>
      {review?.editable && <Deadline label="Edit before" at={review.edit_until} />}
      {["REMOVED", "HIDDEN"].includes(review?.visibility) && <ResponseForm row={review} appeal />}
      {review && review.visibility !== "DELETED" && (
        <MediaPanel label="Review photos">
          <MediaEditor
            title="Review photos"
            kind="REVIEW"
            target={review.media_target}
            shop={review.shop}
            readOnly={!review.editable}
          />
        </MediaPanel>
      )}
      {review && <p>{review.visibility}</p>}
      {!review || review.editable ? (
        <>
          <label>
            {title} stars
            <select value={score} onChange={(e) => setScore(e.target.value)}>
              <option value="">Choose stars</option>
              {[1, 2, 3, 4, 5].map((n) => (
                <option key={n}>{n}</option>
              ))}
            </select>
          </label>
          <label>
            {title} comments (optional)
            <textarea
              className="block w-full border"
              value={text}
              onChange={(e) => setText(e.target.value)}
            />
          </label>
          <span aria-live="polite">{count}/500</span>
          <button
            type="button"
            disabled={!score || count > 500}
            onClick={() =>
              save({
                path,
                subject,
                method: review ? "PUT" : "POST",
                body: { rating: Number(score), text },
              })
            }
          >
            {review ? "Update" : "Publish"} {title.toLowerCase()} rating
          </button>
        </>
      ) : (
        review.visibility !== "DELETED" && (
          <p>
            {review.rating}/5 {review.body}
          </p>
        )
      )}
      {review &&
        review.visibility !== "DELETED" &&
        (deleting ? (
          <>
            <p>Deleting permanently closes this rating opportunity.</p>
            <button type="button" onClick={() => save({ path, method: "DELETE" })}>
              Confirm deletion
            </button>
            <button type="button" onClick={() => setDeleting(false)}>
              Keep rating
            </button>
          </>
        ) : (
          <button type="button" onClick={() => setDeleting(true)}>
            Delete {title.toLowerCase()} rating
          </button>
        ))}
    </fieldset>
  );
}

export function VisitReview({ visit, scope }) {
  const [open, setOpen] = useState(false);
  const client = useQueryClient();
  const base = "/reviews/visits/" + visit;
  const key = ["visit-review", scope, visit];
  const status = useQuery({
    queryKey: key,
    enabled: open,
    gcTime: 0,
    retry: false,
    queryFn: ({ signal }) => request(base, { signal, cache: "no-store" }),
  });
  const change = useMutation({
    mutationFn: ({ path, subject, method, body }) =>
      request(path || base + "/" + subject, { method, body: JSON.stringify(body) }),
    onSuccess: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: key }),
        ...["public-reviews", "shops", "operations", "reputation", "favourites", "review-list"].map(
          (k) => client.invalidateQueries({ queryKey: [k] }),
        ),
      ]),
  });
  const info = status.data;
  const confirmed = info?.customer ? info.received : info?.performed;
  return (
    <div>
      <button type="button" aria-expanded={open} onClick={() => setOpen(!open)}>
        Service confirmation and ratings
      </button>
      {open && (
        <>
          {status.isPending && <p role="status">Checking eligibility...</p>}
          {status.isError && (
            <button type="button" onClick={() => status.refetch()}>
              Retry eligibility check
            </button>
          )}
          {change.isError && (
            <p role="alert">Could not save. Refresh and check your eligibility.</p>
          )}
          {info && !info.available && <p>No verified review opportunity for this appointment.</p>}
          {info?.available && (
            <>
              {info.customer && info.open && (
                <Deadline label="Publish before" at={info.submit_until} />
              )}
              {!info.open && <p>This review opportunity is closed.</p>}
              {info.open && !confirmed && (
                <button
                  type="button"
                  disabled={change.isPending}
                  onClick={() =>
                    change.mutate({
                      method: "PUT",
                      path: base + "/confirm/" + (info.customer ? "RECEIVED" : "PERFORMED"),
                    })
                  }
                >
                  {info.customer
                    ? "I personally received this service"
                    : "I personally performed this service"}
                </button>
              )}
              {confirmed && <p role="status">Confirmation saved.</p>}
              {confirmed && info.open && !(info.received && info.performed) && (
                <p>Waiting for the other confirmation.</p>
              )}
              {info.customer &&
                ["SALON", "BARBER"].map((subject) => {
                  const review = info.reviews.find((item) => item.subject === subject);
                  if (!review && !(info.open && info.received && info.performed)) return null;
                  return (
                    <Editor
                      key={subject + review?.revision}
                      subject={subject}
                      review={review}
                      save={change.mutate}
                      busy={change.isPending}
                    />
                  );
                })}
            </>
          )}
        </>
      )}
    </div>
  );
}

export function PublishedReviews({ slug, staff }) {
  const [order, setOrder] = useState("NEWEST");
  const [page, setPage] = useState(0);
  const { data, isPending, isError, refetch } = useQuery({
    queryKey: ["public-reviews", slug, page, order, staff],
    queryFn: ({ signal }) =>
      request(
        "/shops/" +
          encodeURIComponent(slug) +
          "/reviews?page=" +
          page +
          "&order=" +
          order +
          (staff ? "&staff=" + staff : ""),
        {
          signal,
          skipAuth: true,
        },
      ),
  });
  return (
    <section id={staff ? "barber-reviews-" + staff : "reviews"} className="detail-section">
      <h2>{staff ? "Verified barber ratings" : "Verified salon reviews"}</h2>
      <label>
        Order reviews{" "}
        <select
          value={order}
          onChange={(e) => {
            setOrder(e.target.value);
            setPage(0);
          }}
        >
          <option value="NEWEST">Newest</option>
          <option value="HIGHEST">Highest rated</option>
          <option value="LOWEST">Lowest rated</option>
        </select>
      </label>
      {data?.distribution?.map((row) => (
        <p key={row.rating}>
          {row.rating} stars - {row.votes}
        </p>
      ))}
      {isPending && <p role="status">Loading reviews...</p>}
      {isError && <button onClick={() => refetch()}>Retry loading reviews</button>}
      {data && (
        <>
          <p>
            {data.summary.count
              ? data.summary.average + "/5 from " + data.summary.count + " reviews"
              : "No verified reviews yet."}
          </p>
          {data.rows.map((row) => (
            <article className="my-3 break-words" key={row.id}>
              <strong>
                {row.reviewer} - {row.rating}/5
              </strong>{" "}
              {row.edited && "(edited)"}
              {staff && <p>{row.salon}</p>}
              <p>{row.body}</p>
              {row.reply && <blockquote>Salon reply: {row.reply}</blockquote>}
              <Report id={row.id} />
              <div className="flex flex-wrap gap-2">
                {row.photos?.split(",").map((id, index) => (
                  <img
                    key={id}
                    loading="lazy"
                    width="256"
                    height="256"
                    className="max-w-full rounded-xl"
                    alt={"Visit photo " + (index + 1)}
                    src={
                      apiBaseUrl +
                      "/shops/" +
                      encodeURIComponent(row.slug || slug) +
                      "/review-photos/" +
                      id
                    }
                  />
                ))}
              </div>
            </article>
          ))}
          {page > 0 && <button onClick={() => setPage(page - 1)}>Previous reviews</button>}
          {data.more && <button onClick={() => setPage(page + 1)}>More reviews</button>}
        </>
      )}
    </section>
  );
}
