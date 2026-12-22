import { Existing, MediaPanel } from "./features/media/MediaEditor";
import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { request } from "./lib/api/client";

const categories = ["SPAM", "ABUSE", "IMAGE", "FAKE", "PRIVACY", "HARASSMENT", "OTHER"];
function useAction(id) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ path, method = "POST", body }) =>
      request("/reviews/" + id + path, { method, body: JSON.stringify(body) }),
    onSuccess: () =>
      Promise.all(
        [
          "active-restriction",
          "public-reviews",
          "review-list",
          "visit-review",
          "reputation",
          "shops",
          "favourites",
          "operations",
        ].map((k) => client.invalidateQueries({ queryKey: [k] })),
      ),
  });
}
function Feedback({ action }) {
  return action.isError ? (
    <p role="alert">
      {action.error.status === 401
        ? "Sign in to continue."
        : "Could not save. Check your permissions and refresh."}
    </p>
  ) : action.isSuccess ? (
    <p role="status">Saved.</p>
  ) : null;
}
export function Report({ id }) {
  const action = useAction(id);
  const [reason, setReason] = useState("");
  return (
    <details>
      <summary>Report review</summary>
      <label>
        Report category{" "}
        <select value={reason} onChange={(e) => setReason(e.target.value)}>
          <option value="">Choose a category</option>
          {categories.map((c) => (
            <option key={c}>{c}</option>
          ))}
        </select>
      </label>
      <button
        type="button"
        disabled={!reason || action.isPending || action.isSuccess}
        onClick={() => action.mutate({ path: "/reports/" + reason })}
      >
        Submit report
      </button>
      <Feedback action={action} />
    </details>
  );
}
export function ResponseForm({ row, appeal = false }) {
  const [text, setText] = useState(row.reply || "");
  const action = useAction(row.id);
  if (appeal && row.appeal) return <p>Appeal {row.appeal}</p>;
  return (
    <fieldset className="my-2 grid gap-2" disabled={action.isPending}>
      <label>
        {appeal ? "Explain your appeal (one submission)" : "Salon reply"}
        <textarea
          className="w-full border"
          value={text}
          onChange={(e) => setText(e.target.value)}
        />
      </label>
      <span>{Array.from(text).length}/500</span>
      <button
        type="button"
        disabled={!text.trim() || Array.from(text).length > 500}
        onClick={() =>
          action.mutate({
            path: appeal ? "/appeal" : "/reply",
            method: appeal ? "POST" : "PUT",
            body: { text, revision: row.revision },
          })
        }
      >
        {appeal ? "Submit appeal" : "Save reply"}
      </button>
      {row.reply && (
        <button
          type="button"
          onClick={() =>
            action.mutate({ path: "/reply?revision=" + row.revision, method: "DELETE" })
          }
        >
          Delete reply
        </button>
      )}
      <Feedback action={action} />
    </fieldset>
  );
}
function Decision({ row }) {
  const change = useAction(row.id);
  const [reason, setReason] = useState("");
  const pending = ["SUBMITTED", "UNDER_REVIEW"].includes(row.status);
  const actions = pending
    ? [
        ...(row.status === "SUBMITTED" ? ["START_APPEAL"] : []),
        "ACCEPT_APPEAL",
        "REJECT_APPEAL",
        "CLOSE_APPEAL",
      ]
    : row.visibility === "PUBLISHED"
      ? ["HIDE", "REMOVE", "DISMISS"]
      : row.restricted
        ? []
        : ["RESTORE"];
  return (
    <fieldset disabled={change.isPending}>
      <p>
        {row.visibility} {row.reports}
      </p>
      {row.appeal && (
        <p>
          Appeal ({row.status}) {row.appeal}
        </p>
      )}
      <label>
        Decision reason{" "}
        <select value={reason} onChange={(e) => setReason(e.target.value)}>
          <option value="">Choose reason</option>
          {[...categories, "VERIFIED", "INSUFFICIENT_EVIDENCE"].map((r) => (
            <option key={r}>{r}</option>
          ))}
        </select>
      </label>
      <div className="flex flex-wrap gap-3">
        {actions.map((action) => (
          <button
            className="p-3 underline"
            key={action}
            disabled={!reason}
            onClick={() =>
              change.mutate({ path: "/decision", body: { action, reason, revision: row.revision } })
            }
          >
            {action.replaceAll("_", " ")}
          </button>
        ))}
      </div>
      <Feedback action={change} />
    </fieldset>
  );
}
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function FraudRestriction() {
  const change = useAction("eligibility");
  const [visit, setVisit] = useState("");
  const [reference, setReference] = useState("");
  const [confirmed, setConfirmed] = useState(false);
  const valid = confirmed && uuid.test(visit) && uuid.test(reference);
  return (
    <details>
      <summary>Restrict eligibility for confirmed fraud</summary>
      <fieldset disabled={change.isPending} className="grid gap-3 p-3">
        <p>
          This excludes both ratings and public photos for the visit and stops pending reminders. A
          refund or report alone is insufficient.
        </p>
        <label>
          Visit UUID
          <input
            className="block w-full border"
            value={visit}
            onChange={(e) => {
              setVisit(e.target.value.trim());
              setConfirmed(false);
              change.reset();
            }}
          />
        </label>
        <label>
          Independent case UUID
          <input
            className="block w-full border"
            value={reference}
            onChange={(e) => {
              setReference(e.target.value.trim());
              setConfirmed(false);
              change.reset();
            }}
          />
        </label>
        <label>
          <input
            type="checkbox"
            checked={confirmed}
            onChange={(e) => setConfirmed(e.target.checked)}
          />{" "}
          I verified independent evidence of fraud for this visit.
        </label>
        <button
          type="button"
          disabled={!valid}
          onClick={() =>
            change.mutate(
              {
                path: "/" + visit + "/restrict",
                body: { caseReference: reference, independentlyConfirmed: true },
              },
              {
                onSuccess: () => {
                  setConfirmed(false);
                  setVisit("");
                  setReference("");
                },
              },
            )
          }
        >
          Restrict this visit
        </button>
        <Feedback action={change} />
      </fieldset>
    </details>
  );
}

function ReverseRestriction() {
  const [visit, setVisit] = useState("");
  const [reason, setReason] = useState("");
  const change = useAction("eligibility");
  const lookup = useQuery({
    queryKey: ["active-restriction", visit],
    enabled: uuid.test(visit),
    gcTime: 0,
    retry: false,
    queryFn: ({ signal }) =>
      request("/reviews/eligibility/" + visit + "/restriction", { signal, cache: "no-store" }),
  });
  const active = lookup.data;
  return (
    <details>
      <summary>Correct a fraud restriction</summary>
      <fieldset disabled={change.isPending} className="grid gap-3 p-3">
        <label>
          Restricted visit UUID
          <input
            className="block w-full border"
            value={visit}
            onChange={(e) => {
              setVisit(e.target.value.trim());
              setReason("");
              change.reset();
            }}
          />
        </label>
        {lookup.isFetching && <p role="status">Checking the active decision...</p>}
        {lookup.isError && (
          <p role="alert">
            No accessible active restriction.{" "}
            <button type="button" onClick={() => lookup.refetch()}>
              Check again
            </button>
          </p>
        )}
        {active && !lookup.isError && (
          <>
            <p>
              Case {active.case_reference} · {active.decided_at}
            </p>
            <p>
              Reverse only this decision. Other moderation decisions and reminder preferences still
              apply.
            </p>
            <label>
              Correction reason
              <select value={reason} onChange={(e) => setReason(e.target.value)}>
                <option value="">Choose reason</option>
                <option value="WRONG_VISIT">Wrong visit</option>
                <option value="CASE_OVERTURNED">Case overturned</option>
                <option value="EVIDENCE_CORRECTED">Evidence corrected</option>
              </select>
            </label>
            <button
              type="button"
              disabled={!reason || lookup.isFetching}
              onClick={() =>
                change.mutate(
                  {
                    path: "/" + visit + "/reverse",
                    body: { decision: active.decision, reason },
                  },
                  {
                    onSuccess: () => {
                      setVisit("");
                      setReason("");
                    },
                  },
                )
              }
            >
              Reverse restriction
            </button>
          </>
        )}
        <Feedback action={change} />
      </fieldset>
    </details>
  );
}

export function ReviewList({ shop }) {
  const [page, setPage] = useState(0);
  const url = shop ? "/reviews/owner/" + shop : "/reviews/queue";
  const q = useQuery({
    queryKey: ["review-list", url, page],
    gcTime: 0,
    retry: false,
    queryFn: ({ signal }) => request(url + "?page=" + page, { signal, cache: "no-store" }),
  });
  return (
    <section className="my-4">
      <h2>{shop ? "Published reviews" : "Moderation queue"}</h2>
      {!shop && (
        <>
          <FraudRestriction />
          <ReverseRestriction />
        </>
      )}
      {q.isPending && <p role="status">Loading reviews...</p>}
      {q.isError && <button onClick={() => q.refetch()}>Retry reviews</button>}
      {q.data?.length === 0 && <p>No reviews on this page.</p>}
      {q.data?.map((row) => (
        <article
          className="my-3 rounded-xl border p-4 break-words"
          key={row.id + ":" + row.revision}
        >
          <strong>
            {row.subject} {row.rating}/5 {row.edited && "(edited)"}
          </strong>
          {!shop && row.visit && (
            <p>
              Visit {row.visit} {row.restricted && "(eligibility restricted)"}
            </p>
          )}
          <p>{row.body}</p>
          {!shop && row.photos && (
            <MediaPanel label="Inspect reported photos">
              {row.photos.split(",").map((id, index) => (
                <Existing
                  key={id}
                  review={row.id}
                  item={{ id, kind: "REVIEW" }}
                  title={"Review evidence " + (index + 1)}
                />
              ))}
            </MediaPanel>
          )}
          {shop ? <ResponseForm row={row} /> : <Decision row={row} />}
        </article>
      ))}
      {page > 0 && <button onClick={() => setPage(page - 1)}>Previous</button>}
      {q.data?.length === 20 && <button onClick={() => setPage(page + 1)}>Next</button>}
    </section>
  );
}
