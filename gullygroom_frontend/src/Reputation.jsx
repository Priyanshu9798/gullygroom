import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { request } from "./lib/api/client";

function Score({ score }) {
  return (
    <span>
      {score.votes ? score.average + "/5 from " + score.votes + " ratings" : "No reviews yet"}
    </span>
  );
}
export default function Reputation({ shop }) {
  const [open, setOpen] = useState(false);
  const [days, setDays] = useState("30");
  const [start, setStart] = useState("");
  const [end, setEnd] = useState("");
  const custom = days === "custom";
  const valid =
    !custom ||
    (start && end && start <= end && Date.parse(end) - Date.parse(start) < 365 * 86400000);
  const params = new URLSearchParams(custom ? { start, end } : { days });
  if (shop) params.set("shop", shop.id);
  const { data, isError, isPending, refetch } = useQuery({
    queryKey: ["reputation", params.toString()],
    enabled: open && !!valid,
    retry: false,
    gcTime: 0,
    queryFn: ({ signal }) => request("/reputation?" + params, { signal, cache: "no-store" }),
  });
  return (
    <details className="my-4 rounded-xl border p-4" onToggle={(e) => setOpen(e.currentTarget.open)}>
      <summary className="cursor-pointer font-bold">
        {shop ? shop.name + " reputation" : "My barber reputation"}
      </summary>
      <div className="flex flex-wrap gap-3 py-4">
        <label>
          Period{" "}
          <select value={days} onChange={(e) => setDays(e.target.value)}>
            {[7, 30, 90].map((n) => (
              <option value={n} key={n}>
                Last {n} days
              </option>
            ))}
            <option value="custom">Custom</option>
          </select>
        </label>
        {custom && (
          <>
            <label>
              From <input type="date" value={start} onChange={(e) => setStart(e.target.value)} />
            </label>
            <label>
              Through <input type="date" value={end} onChange={(e) => setEnd(e.target.value)} />
            </label>
          </>
        )}
      </div>
      {!valid ? (
        <p>Choose a period of 1 to 365 days.</p>
      ) : isPending ? (
        <p role="status">Loading ratings...</p>
      ) : isError ? (
        <button onClick={() => refetch()}>Retry ratings</button>
      ) : (
        <>
          <p>
            All time <Score score={data.lifetime} />
          </p>
          <p>
            {data.start} to {data.end} ({data.zone}) <Score score={data.period} />
          </p>
          {data.distribution.map((r) => (
            <p key={r.rating}>
              {r.rating} stars <meter value={r.votes} max={data.period.votes} /> {r.votes}
            </p>
          ))}
          {data.trend.length > 0 && (
            <details>
              <summary>Daily ratings and volume</summary>
              {data.trend.map((r) => (
                <p key={r.day}>
                  {r.day} <Score score={r} />
                </p>
              ))}
            </details>
          )}
          {shop && (
            <>
              <p>{data.period.awaiting} salon reviews awaiting a reply</p>
              <h3>Barber ratings at this salon</h3>
              {!data.barbers.length && <p>No barber ratings in this period.</p>}
              {data.barbers.map((b, i) => (
                <p key={i}>
                  {b.barber} <Score score={b} />
                </p>
              ))}
              <h3>Verified repeat visits</h3>
              {!data.retention.length && <p>Not enough verified customers to show this group.</p>}
              {data.retention.map((r) => (
                <p key={r.day || "total"}>
                  {r.day || "Period"} - {r.returning_customers} returning customers of {r.customers}
                  , {r.repeat_visits} repeat visits
                </p>
              ))}
            </>
          )}
          {data.recent?.map((r, i) => (
            <p className="break-words" key={i}>
              {r.rating}/5 {r.body}
            </p>
          ))}
        </>
      )}
    </details>
  );
}
