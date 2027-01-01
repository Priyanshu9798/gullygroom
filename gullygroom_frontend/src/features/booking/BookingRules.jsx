import { useState } from "react";
import { request } from "@/lib/api/client";

export function BookingRules({ shop, refresh }) {
  const path = "/owner/shops/" + shop + "/policies";
  const [policy, set] = useState(null);
  const [message, notify] = useState("");
  const [busy, wait] = useState(false);
  async function load(body) {
    wait(true);
    notify("");
    try {
      const result = await request(
        path,
        body ? { method: "PUT", body: JSON.stringify(body) } : { cache: "no-store" },
      );
      set(result);
      if (body) {
        notify("Booking rules saved.");
        refresh();
      }
    } catch (e) {
      notify(e.message);
    } finally {
      wait(false);
    }
  }
  return (
    <details
      onToggle={(e) => {
        if (e.currentTarget.open && !policy) load();
      }}
    >
      <summary>Booking rules</summary>
      <p role="status">{busy ? "Loading rules…" : message}</p>
      {message && (
        <button disabled={busy} onClick={() => load()}>
          Reload rules
        </button>
      )}
      {policy && (
        <form
          className="grid"
          key={policy.revision}
          onSubmit={(e) => {
            e.preventDefault();
            const form = new FormData(e.currentTarget);
            const values = Object.fromEntries([...form].map(([k, v]) => [k, Number(v)]));
            load({
              ...policy,
              ...values,
              walkInsAccepted: form.has("walkInsAccepted"),
              groupBookingAccepted: form.has("groupBookingAccepted"),
              reconcile: true,
            });
          }}
        >
          {policy.legacy && <p>{policy.legacy}</p>}
          <p>
            Effective rules below. Online token and salon balance are required. Cancellation is free
            before start. Cleanup uses the larger of the salon minimum and total service buffers.
          </p>
          {Object.entries({
            slotMinutes: "Slot minutes (5,10,15,20,30,60)",
            minAdvanceMinutes: "Minimum notice (minutes)",
            maxAdvanceDays: "Booking window (days)",
            lateGraceMinutes: "Grace (10–15 minutes)",
            cleanupBufferMinutes: "Minimum cleanup minutes",
          }).map(([key, label]) => (
            <label key={key}>
              {label} <input required name={key} type="number" defaultValue={policy[key]} />
            </label>
          ))}
          <label>
            <input type="checkbox" name="walkInsAccepted" defaultChecked={policy.walkInsAccepted} />{" "}
            Allow walk-ins
          </label>
          <label>
            <input
              type="checkbox"
              name="groupBookingAccepted"
              defaultChecked={policy.groupBookingAccepted}
            />{" "}
            Allow groups
          </label>
          {policy.revision === 0 && (
            <label>
              <input type="checkbox" required /> I reviewed and adopt these effective rules.
            </label>
          )}
          <button disabled={busy}>Save rules</button>
        </form>
      )}
    </details>
  );
}
