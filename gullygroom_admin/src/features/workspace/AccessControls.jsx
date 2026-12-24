import { useState } from "react";
import { request, logoutAll } from "@/lib/api/client";
export function Sessions() {
  const [rows, set] = useState(null);
  const [busy, wait] = useState(false);
  const [message, notify] = useState("");
  async function load(row) {
    if (row && !window.confirm(row === "all" ? "Sign out all devices?" : "Revoke this session?"))
      return;
    wait(true);
    notify("");
    try {
      if (row === "all") return await logoutAll();
      if (row) await request("/users/me/sessions/" + row.id, { method: "DELETE" });
      set(await request("/users/me/sessions", { cache: "no-store" }));
      if (row) notify("Session revoked. Existing access expires at token expiry.");
    } catch (e) {
      notify(e.message);
    } finally {
      wait(false);
    }
  }
  return (
    <section>
      <h2>Active sessions</h2>
      <button disabled={busy} onClick={() => load()}>
        List sessions
      </button>
      {rows?.length === 0 && <p>No active sessions.</p>}
      {rows?.map((r) => (
        <div key={r.id}>
          {r.deviceLabel || "Device"} · {new Date(r.createdAt).toLocaleString()}{" "}
          {r.current ? (
            "Current session"
          ) : (
            <button disabled={busy} onClick={() => load(r)}>
              Revoke session
            </button>
          )}
        </div>
      ))}
      <button disabled={busy} onClick={() => load("all")}>
        Sign out all devices
      </button>
      <p role="status">{busy ? "Loading…" : message}</p>
    </section>
  );
}
export function Accounts() {
  const [data, set] = useState(null);
  const [busy, wait] = useState(false);
  const [message, notify] = useState("");
  async function search(prefix, page, row, status) {
    let reason;
    if (row) {
      reason = window.prompt("Reason for changing " + row.email + " to " + status)?.trim();
      if (!reason || !window.confirm("Change " + row.email + " to " + status + "?")) return;
    }
    wait(true);
    notify("");
    set(null);
    try {
      if (row)
        await request("/users/" + row.id + "/status", {
          method: "PATCH",
          body: JSON.stringify({ status, reason }),
        });
      set({
        ...(await request("/users/lookup?" + new URLSearchParams({ prefix, page }), {
          cache: "no-store",
        })),
        prefix,
        page,
      });
      if (row) notify("Account status updated.");
    } catch (e) {
      notify(e.message);
    } finally {
      wait(false);
    }
  }
  return (
    <section className="break-words">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          search(e.target.elements.prefix.value, 0);
        }}
      >
        <label>
          Account email prefix <input name="prefix" required minLength={5} maxLength={254} />
        </label>
        <button disabled={busy}>Find accounts</button>
      </form>
      <p role="status">{busy ? "Loading…" : message}</p>
      {data && (
        <>
          {!data.rows.length && <p>No matches.</p>}
          {data.rows.map((row) => (
            <div key={row.id} className="my-4">
              {row.email} · {row.role} · {row.status}
              {row.role !== "ADMIN" &&
                !["PENDING_VERIFICATION", "DELETED"].includes(row.status) &&
                ["ACTIVE", "SUSPENDED", "BANNED"]
                  .filter((v) => v !== row.status)
                  .map((v) => (
                    <button
                      className="p-2"
                      key={v}
                      onClick={() => search(data.prefix, data.page, row, v)}
                    >
                      {v}
                    </button>
                  ))}
            </div>
          ))}
          <button disabled={!data.page} onClick={() => search(data.prefix, data.page - 1)}>
            Previous
          </button>
          <button disabled={!data.more} onClick={() => search(data.prefix, data.page + 1)}>
            Next
          </button>
        </>
      )}
    </section>
  );
}
