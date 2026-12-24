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
