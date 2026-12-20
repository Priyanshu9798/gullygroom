import { useState } from "react";
import { request } from "@/lib/api/client";
import { useResource } from "./api";

export default function Holidays({ path }) {
  const query = useResource(path);
  const [current, edit] = useState(null);
  const [busy, setBusy] = useState(false);
  const [message, notify] = useState("");
  const [closed, close] = useState(true);
  function select(row) {
    edit(row);
    close(row?.closed ?? true);
  }
  async function write(row, body) {
    if (!body && !window.confirm("Remove this salon holiday?")) return;
    setBusy(true);
    try {
      await request(
        path +
          (row ? "/" + row.id : "") +
          (!body ? "?revision=" + encodeURIComponent(row.revision) : ""),
        {
          method: !body ? "DELETE" : row ? "PATCH" : "POST",
          body: body ? JSON.stringify({ ...body, revision: row?.revision }) : undefined,
        },
      );
      select(null);
      await query.refetch();
      notify("Salon calendar updated.");
    } catch (e) {
      notify(e.message);
      await query.refetch();
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="grid gap-3 p-4">
      <h2>Salon holidays and special hours (IST)</h2>
      {query.isPending && <p>Loading closures…</p>}
      {query.isError && <button onClick={() => query.refetch()}>Retry loading holidays</button>}
      {query.data?.length === 0 && <p>No salon closures configured.</p>}
      {query.data?.map((row) => (
        <div key={row.id}>
          {row.startDate} – {row.endDate}{" "}
          {row.closed ? "Closed" : row.specialOpenTime + "–" + row.specialCloseTime} {row.reason}
          <button disabled={busy} onClick={() => select(row)}>
            Edit holiday
          </button>
          <button disabled={busy} onClick={() => write(row)}>
            Remove holiday
          </button>
        </div>
      ))}
      <form
        className="grid gap-2"
        key={current?.id || query.dataUpdatedAt}
        onSubmit={(e) => {
          e.preventDefault();
          write(current, { ...Object.fromEntries(new FormData(e.currentTarget)), closed });
        }}
      >
        {[
          "startDate",
          "endDate",
          ...(closed ? [] : ["specialOpenTime", "specialCloseTime"]),
          "reason",
        ].map((k) => (
          <label key={k}>
            {k.replace(/[A-Z]/g, (c) => " " + c.toLowerCase())}{" "}
            <input
              required
              name={k}
              maxLength={300}
              defaultValue={current?.[k]}
              type={k.endsWith("Date") ? "date" : k.endsWith("Time") ? "time" : "text"}
            />
          </label>
        ))}
        <label>
          <input type="checkbox" checked={closed} onChange={(e) => close(e.target.checked)} />
          Closed all day
        </label>
        <button disabled={busy || !query.data}>{current ? "Update holiday" : "Add holiday"}</button>
        {current && (
          <button type="button" onClick={() => select(null)}>
            Cancel edit
          </button>
        )}
      </form>
      <p role="status">{message}</p>
    </section>
  );
}
