import { useEffect, useState, useRef } from "react";
import { request } from "@/lib/api/client";

export default function WalkIn({ shop, scope, refresh }) {
  const key = "visitQueue." + scope + "." + shop;
  const [menu, setMenu] = useState([]);
  const [pending, setPending] = useState(() => JSON.parse(localStorage.getItem(key) || "[]"));
  const [message, setMessage] = useState("");
  const [busy, setBusy] = useState(false);
  const active = useRef(false);
  function save(next) {
    localStorage.setItem(key, JSON.stringify(next));
    setPending(next);
  }
  async function send(rows) {
    if (active.current) return;
    active.current = true;
    setBusy(true);
    try {
      for (const row of rows) {
        await request("/visits/walk", { method: "POST", body: JSON.stringify(row) });
        save(JSON.parse(localStorage.getItem(key) || "[]").filter((x) => x.id !== row.id));
        setMessage("Appointment registered.");
        refresh();
      }
    } catch (e) {
      setMessage("Provisional entry needs review. " + e.message);
    } finally {
      active.current = false;
      setBusy(false);
    }
  }
  useEffect(() => {
    request("/visits/walk-menu/" + shop)
      .then(setMenu)
      .catch((e) => setMessage(e.message));
  }, [shop]);
  useEffect(() => {
    const sync = () => {
      if (pending.length) send(pending);
    };
    window.addEventListener("online", sync);
    return () => window.removeEventListener("online", sync);
  });
  function submit(e) {
    e.preventDefault();
    if (active.current) return;
    const form = new FormData(e.currentTarget);
    const { chair, staff, service } = menu[Number(form.get("item"))];
    const row = {
      id: crypto.randomUUID(),
      name: form.get("guest"),
      phone: form.get("phone"),
      method: form.get("method"),
      offline: !navigator.onLine,
      pick: {
        shop,
        chair,
        staff,
        services: [service],
        mode: "SPECIFIC",
        start: new Date(form.get("time") + ":00+05:30").toISOString(),
      },
    };
    save([...pending, row]);
    if (navigator.onLine) send([row]);
    else setMessage("Provisional until connected.");
    e.currentTarget.reset();
  }
  return (
    <details>
      <summary>Register walk-in ({pending.length} provisional)</summary>
      <form onSubmit={submit} className="grid gap-3 py-3">
        <input name="guest" required maxLength={80} placeholder="Customer name" />
        <input name="phone" type="tel" placeholder="Optional phone" />
        <select name="item" aria-label="Service and chair">
          {menu.map((x, i) => (
            <option key={i} value={i}>
              {x.treatment} · {x.barber} · chair {x.seat}
            </option>
          ))}
        </select>
        <label>
          Start IST <input required type="datetime-local" name="time" />
        </label>
        <select name="method" aria-label="Payment method">
          {["UNPAID", "CASH", "CARD", "UPI"].map((x) => (
            <option key={x}>{x}</option>
          ))}
        </select>
        <small>
          Provisional entries stay on this device until accepted or discarded. Use a private device.
        </small>
        <button disabled={busy || !menu.length}>Register</button>
      </form>
      <p role="status">{message}</p>
      {pending.map((row) => (
        <div key={row.id}>
          {row.name} · {row.pick.start}{" "}
          <button disabled={busy} onClick={() => send([row])}>
            Retry
          </button>{" "}
          <button
            disabled={busy}
            onClick={() => {
              if (window.confirm("Discard local entry? Check the calendar first."))
                save(pending.filter((x) => x.id !== row.id));
            }}
          >
            Discard local copy
          </button>
        </div>
      ))}
    </details>
  );
}
