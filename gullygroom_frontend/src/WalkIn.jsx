import { useEffect, useState, useRef } from "react";
import { request } from "@/lib/api/client";

import { draft, localStart, sanitizeQueues } from "./walkQueue";

export default function WalkIn(props) {
  return <ScopedWalk key={props.scope + "." + props.shop} {...props} />;
}
function ScopedWalk({ shop, scope, refresh }) {
  const key = "visitQueue." + scope + "." + shop;
  const [menu, setMenu] = useState([]);
  const [message, setMessage] = useState(() => sanitizeQueues());
  const [pending, setPending] = useState(() => {
    try {
      return JSON.parse(localStorage.getItem(key) || "[]").map((r) => draft(r, shop));
    } catch {
      return [];
    }
  });
  const rows = useRef(pending);
  const [editing, setEditing] = useState(null);
  const formRef = useRef(null);
  const [busy, setBusy] = useState(false);
  const active = useRef(false);
  const alive = useRef(true);
  const [warning, warn] = useState("");
  function save(next) {
    rows.current = next;
    setPending(next);
    try {
      localStorage.setItem(key, JSON.stringify(next.map((r) => draft(r, shop))));
      warn("");
    } catch {
      warn("Could not save drafts. Keep this page open and check the calendar before retrying.");
    }
  }
  async function send(batch) {
    if (active.current) return;
    active.current = true;
    setBusy(true);
    try {
      for (const row of batch) {
        if (!alive.current) break;
        if (!row.name || row.problem === "Review conflict") continue;
        let problem;
        if (Date.now() - row.created >= 86400000 || Date.parse(row.pick.start) <= Date.now())
          problem = "Choose a future start";
        else
          try {
            await request("/visits/walk", {
              method: "POST",
              body: JSON.stringify({
                ...draft(row, shop),
                created: undefined,
                name: row.name,
                phone: row.phone,
              }),
            });
          } catch (e) {
            problem =
              !e.status || e.status >= 500 || [408, 429].includes(e.status)
                ? "Retry on reconnect"
                : "Review conflict";
          }
        if (!alive.current) break;
        save(
          rows.current.flatMap((r) => (r.id !== row.id ? [r] : problem ? [{ ...r, problem }] : [])),
        );
        setMessage(
          problem
            ? "Provisional entry needs review. Check history first."
            : "Appointment registered.",
        );
        if (!problem) refresh();
      }
    } finally {
      active.current = false;
      setBusy(false);
    }
  }
  useEffect(() => {
    alive.current = true;
    request("/visits/walk-menu/" + shop)
      .then(setMenu)
      .catch((e) => setMessage(e.message));
    return () => {
      alive.current = false;
    };
  }, [shop]);
  useEffect(() => {
    const sync = () => {
      if (rows.current.some((r) => r.name)) send(rows.current);
    };
    if (navigator.onLine && !active.current && rows.current.some((r) => r.name && !r.problem))
      sync();
    window.addEventListener("online", sync);
    return () => window.removeEventListener("online", sync);
  });
  function submit(e) {
    e.preventDefault();
    if (active.current) return;
    const form = new FormData(e.currentTarget);
    const { chair, staff, service } = menu[Number(form.get("item"))];
    const row = {
      id: editing?.id ?? crypto.randomUUID(),
      created: editing?.created ?? Date.now(),
      name: form.get("guest"),
      phone: form.get("phone"),
      method: form.get("method"),
      offline: editing?.offline ?? !navigator.onLine,
      pick: {
        shop,
        chair,
        staff,
        services: [service],
        mode: "SPECIFIC",
        start: new Date(form.get("time") + ":00+05:30").toISOString(),
      },
    };
    save([...rows.current.filter((r) => r.id !== row.id), row]);
    setEditing(null);
    if (navigator.onLine) send([row]);
    else
      setMessage("Provisional until connected. Re-enter contact details if you leave this screen.");
    e.currentTarget.reset();
  }
  return (
    <details>
      <summary>Register walk-in ({pending.length} provisional)</summary>
      <form ref={formRef} onSubmit={submit} className="grid gap-3 py-3">
        <input
          name="guest"
          aria-label="Walk-in customer name"
          required
          maxLength={80}
          placeholder="Customer name"
        />
        <input
          name="phone"
          aria-label="Walk-in optional phone"
          type="tel"
          placeholder="Optional phone"
        />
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
          Drafts expire after 24 hours. Names and phones stay only on this screen. Re-enter after
          leaving or signing out. Check history before correcting an uncertain submission.
        </small>
        <button disabled={busy || !menu.length}>{editing ? "Resubmit draft" : "Register"}</button>
      </form>
      <p role="status">
        {message} {warning}
      </p>
      {pending.map((row) => (
        <div key={row.id}>
          {localStart(row.pick.start)} · {row.id.slice(0, 8)} ·{" "}
          {row.problem || (!row.name ? "Re-enter contact details" : "Pending")}{" "}
          <button
            disabled={busy}
            onClick={() => {
              const i = menu.findIndex(
                (m) =>
                  m.staff === row.pick.staff &&
                  m.chair === row.pick.chair &&
                  m.service === row.pick.services[0],
              );
              if (i < 0)
                return setMessage(
                  "Assignment unavailable. Check the calendar and register another valid service.",
                );
              const fields = formRef.current.elements;
              fields.item.value = String(i);
              fields.method.value = row.method;
              fields.time.value = new Date(Date.parse(row.pick.start) + 330 * 60000)
                .toISOString()
                .slice(0, 16);
              fields.guest.value = row.name || "";
              fields.phone.value = row.phone || "";
              setEditing(row);
              fields.guest.focus();
            }}
          >
            Review and retry
          </button>{" "}
          <button
            disabled={busy}
            onClick={() => {
              if (window.confirm("Discard local entry? Check the calendar first.")) {
                save(rows.current.filter((x) => x.id !== row.id));
                setEditing(null);
                formRef.current.reset();
              }
            }}
          >
            Discard local copy
          </button>
        </div>
      ))}
    </details>
  );
}
