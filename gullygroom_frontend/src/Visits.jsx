import WalkIn from "./WalkIn";
import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { request } from "@/lib/api/client";

const post = (path, body = {}) =>
  request("/visits" + path, { method: "POST", body: JSON.stringify(body) });
const when = (value) =>
  new Date(value).toLocaleString("en-IN", {
    timeZone: "Asia/Kolkata",
    dateStyle: "medium",
    timeStyle: "short",
  }) + " IST";
const button = "rounded-xl bg-orange-700 px-4 py-2 text-white font-semibold disabled:opacity-50";
const card = "grid gap-3 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm";
const labels = {
  REQUESTED: "Waiting for owner",
  PAY: "Approved · payment due",
  CONFIRMED: "Confirmed",
  DONE: "Completed",
  CANCELLED: "Cancelled",
  EXPIRED: "Expired",
  DECLINED: "Declined",
};

async function checkout() {
  if (window.Razorpay) return;
  await new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.src = "https://checkout.razorpay.com/v1/checkout.js";
    script.onload = resolve;
    script.onerror = () => reject(new Error("Checkout unavailable. Please retry."));
    document.head.appendChild(script);
  });
}

export default function Visits({ book = false, owner = false, staff = false }) {
  const { shopId, bookingId } = useParams();
  const go = useNavigate();
  const [query, setQuery] = useState("");
  const [day, setDay] = useState("");
  const [status, setStatus] = useState("");
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    if (book) return;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [book]);
  const [data, setData] = useState(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [revision, reload] = useState(0);
  const [choice, select] = useState(0);
  const [notes, setNotes] = useState("");
  const [guests, setGuests] = useState([]);
  const [parallel, setParallel] = useState(false);
  const [preview, setPreview] = useState(null);
  const [move, setMove] = useState(null);
  const [date, setDate] = useState("");
  const [mode, setMode] = useState("AUTO");
  const [extra, setExtra] = useState([]);
  const [slots, setSlots] = useState(null);
  const [review, setReview] = useState(null);
  useEffect(() => {
    let live = true;
    const url = book
      ? "/visits/menu?slug=" + encodeURIComponent(shopId)
      : "/visits?owner=" + owner + "&staff=" + staff;
    async function load() {
      try {
        const result = await request(url, { cache: "no-store" });
        if (live && book) {
          const unique = new Map();
          for (const row of result) {
            unique.set(row.service + "-any", { ...row, staff: 0, barber: "Any available" });
            unique.set(row.service + "-" + row.staff, row);
          }
          setData([...unique.values()]);
        } else if (live) setData(result);
      } catch (e) {
        if (live) setError(e.message);
      }
    }
    load();
    const timer = book ? null : setInterval(load, 15000);
    return () => {
      live = false;
      clearInterval(timer);
    };
  }, [book, shopId, owner, staff, revision]);

  async function run(fn) {
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      await fn();
    } catch (e) {
      setError(e.message || "Please refresh and try again.");
    } finally {
      setBusy(false);
      reload((n) => n + 1);
    }
  }
  const groupKey = JSON.stringify([guests, parallel, review?.id, notes]);
  const groupQuote = preview?.key === groupKey ? preview : null;
  const dateKey = (value) =>
    new Date(value).toLocaleDateString("sv-SE", { timeZone: "Asia/Kolkata" });
  const rows = data?.rows?.filter(
    (v) =>
      (!bookingId || v.id === bookingId) &&
      (!day || dateKey(v.starts) === day) &&
      (!status ||
        (status === "Past"
          ? Date.parse(v.finishes) < now
          : status === "Upcoming"
            ? Date.parse(v.finishes) >= now
            : v.state === status)) &&
      [v.id, v.guest, v.salon, v.barber, v.treatment, "chair " + v.seat]
        .join(" ")
        .toLowerCase()
        .includes(query.toLowerCase()),
  );
  const option = book && data?.[choice];
  async function check() {
    const { staff, shop, service } = option;
    const pick = {
      staff,
      chair: 0,
      shop,
      services: [service, ...extra],
      mode: staff ? "SPECIFIC" : mode,
    };
    setReview(null);
    setSlots(await post("/slots", { pick, date }));
  }
  async function sync(id) {
    const result = await post("/" + id + "/sync");
    if (result.received === false)
      throw new Error("Payment not captured yet. Check payment again before retrying.");
  }
  async function pay(id) {
    await checkout();
    const order = await post("/" + id + "/order");
    await new Promise((resolve, reject) => {
      const modal = new window.Razorpay({
        ...order,
        name: "GullyGroom",
        description: "Test deposit",
        handler: (data) =>
          post("/" + id + "/verify", data).then(
            (result) =>
              result.received
                ? resolve()
                : reject(new Error("Capture pending. Check payment again.")),
            reject,
          ),
        modal: { ondismiss: () => resolve() },
      });
      modal.open();
    });
  }
  return (
    <main className="mx-auto grid max-w-2xl gap-5 px-4 py-8 text-stone-900">
      <Link to={owner ? "/owner/dashboard" : "/shops"}>
        ← {owner ? "Owner dashboard" : "Salons"}
      </Link>
      <h1 className="text-3xl font-bold">
        {book
          ? "Book an appointment"
          : staff
            ? "My agenda"
            : owner
              ? "Appointment book"
              : "My appointments"}
      </h1>
      <p className="text-sm">Test checkout · Review your booking fee before reserving.</p>
      {error && (
        <p role="alert" className="text-red-800">
          {error}
        </p>
      )}
      {!data && !error && <p>Loading…</p>}
      {book && <Link to="/account/bookings">My appointments →</Link>}
      {book && data && !option && <p>No bookable staff, chairs or services here yet.</p>}
      {option && (
        <section className={card}>
          <h2 className="text-xl font-bold">{option.salon}</h2>
          <label>
            Service · barber
            <select
              disabled={busy}
              value={choice}
              className="block w-full rounded-lg border p-3"
              onChange={(e) => {
                select(Number(e.target.value));
                setSlots(null);
                setExtra([]);
                setReview(null);
              }}
            >
              {data.map((o, i) => (
                <option key={i} value={i}>
                  {o.treatment} · {o.barber}
                </option>
              ))}
            </select>
          </label>
          <fieldset disabled={busy}>
            <legend>Additional services</legend>
            {data
              .filter((x) => !x.staff && x.service !== option.service)
              .map((x) => (
                <label key={x.service} className="block">
                  <input
                    type="checkbox"
                    checked={extra.includes(x.service)}
                    onChange={(e) => {
                      setExtra(
                        e.target.checked
                          ? [...extra, x.service]
                          : extra.filter((id) => id !== x.service),
                      );
                      setReview(null);
                      setSlots(null);
                    }}
                  />{" "}
                  {x.treatment}
                </label>
              ))}
          </fieldset>
          {!option.staff && (
            <label>
              Assignment{" "}
              <select
                disabled={busy}
                value={mode}
                onChange={(e) => {
                  setMode(e.target.value);
                  setReview(null);
                  setSlots(null);
                }}
              >
                <option value="AUTO">Balance workloads</option>
                <option value="FASTEST">Earliest finish</option>
                <option value="ANY">Any eligible barber</option>
              </select>
            </label>
          )}
          <label>
            Date in India{" "}
            <input
              disabled={busy}
              type="date"
              value={date}
              onChange={(e) => {
                setDate(e.target.value);
                setSlots(null);
                setReview(null);
              }}
            />
          </label>
          <button className={button} disabled={busy || !date} onClick={() => run(check)}>
            Find times
          </button>
          {busy && (
            <div role="status" className="animate-pulse bg-stone-100 p-4">
              Checking availability…
            </div>
          )}
          {slots?.length === 0 && <p>No openings. Try another date or barber.</p>}
          <div className="flex flex-wrap gap-2">
            {slots?.map((q) => (
              <button
                key={q.pick.start}
                className={button}
                disabled={busy}
                onClick={() =>
                  setReview({ ...q, id: crypto.randomUUID(), instant: option.instant })
                }
              >
                {when(q.pick.start)} · {q.barber} · ₹{q.price}
              </button>
            ))}
          </div>
          {review && (
            <>
              <p>
                {when(review.pick.start)} – {when(review.completion)}
              </p>
              <p>
                {review.barber} · Chair {review.seat}
              </p>
              <p>
                ₹{review.price} services · ₹{review.token / 100} online fee (
                {review.additional ? "additional" : "credited"}) · ₹{review.atSalon.toFixed(2)} at
                salon
              </p>
              <fieldset disabled={busy} className="grid gap-2">
                <legend>Friends and family</legend>
                {guests.map((g, index) => (
                  <div key={index}>
                    <input
                      aria-label="Guest name"
                      placeholder="Guest name"
                      maxLength={80}
                      value={g.name}
                      onChange={(e) =>
                        setGuests(
                          guests.map((x, i) => (i === index ? { ...x, name: e.target.value } : x)),
                        )
                      }
                    />
                    {data
                      .filter((x) => !x.staff)
                      .map((x) => (
                        <label className="block" key={x.service}>
                          <input
                            type="checkbox"
                            checked={g.services.includes(x.service)}
                            onChange={(e) =>
                              setGuests(
                                guests.map((y, i) =>
                                  i === index
                                    ? {
                                        ...y,
                                        services: e.target.checked
                                          ? [...g.services, x.service]
                                          : g.services.filter((id) => id !== x.service),
                                      }
                                    : y,
                                ),
                              )
                            }
                          />
                          {x.treatment}
                        </label>
                      ))}
                    <button onClick={() => setGuests(guests.filter((_, i) => i !== index))}>
                      Remove guest
                    </button>
                  </div>
                ))}
                {guests.length < 5 && (
                  <button
                    onClick={() =>
                      setGuests([...guests, { name: "", services: review.pick.services }])
                    }
                  >
                    + Add guest
                  </button>
                )}
                {guests.length > 0 && (
                  <label>
                    <input
                      type="checkbox"
                      checked={parallel}
                      onChange={(e) => setParallel(e.target.checked)}
                    />{" "}
                    Start together instead of one after another
                  </label>
                )}
                {groupQuote && (
                  <>
                    <strong>Group services ₹{groupQuote.total} · one booking fee</strong>
                    {groupQuote.guests.map((q, i) => (
                      <p key={i}>
                        {guests[i].name} · {q.barber} · {when(q.pick.start)} · ₹{q.price}
                      </p>
                    ))}
                  </>
                )}
              </fieldset>
              <label>
                Instructions (optional)
                <textarea
                  className="block w-full rounded-lg border p-3"
                  maxLength={300}
                  value={notes}
                  onChange={(e) => setNotes(e.target.value)}
                />
              </label>
              <p>
                {review.instant ? "Instant approval." : "Owner approval required."} Pay before the
                displayed deadline.
              </p>
              <button
                className={button}
                disabled={busy}
                onClick={() =>
                  run(async () => {
                    const { id, pick, price, release, instant } = review;
                    const primary = {
                      id,
                      pick,
                      price,
                      release,
                      instant,
                      token: review.token,
                      additional: review.additional,
                      notes,
                    };
                    if (guests.length) {
                      const result = await post("/group", {
                        primary,
                        guests,
                        parallel,
                        signature: groupQuote?.signature,
                      });
                      if (!groupQuote) {
                        setPreview({ ...result, key: groupKey });
                        return;
                      }
                    } else await post("", primary);
                    go("/account/bookings");
                  })
                }
              >
                {guests.length && !groupQuote
                  ? "Review group"
                  : review.instant
                    ? "Hold & continue"
                    : "Request appointment"}
              </button>
            </>
          )}
        </section>
      )}
      {!book &&
        data?.reception?.map((s) => (
          <section className={card} key={s.id}>
            <strong>{s.name}</strong>
            <WalkIn scope={data.queueScope} shop={s.id} refresh={() => reload((n) => n + 1)} />
          </section>
        ))}
      {!book &&
        data?.shops?.map((s) => (
          <section className={card} key={s.id}>
            <strong>{s.name}</strong>
            <details>
              <summary>Booking rules</summary>
              <form
                className="grid"
                onSubmit={(e) => {
                  e.preventDefault();
                  const values = Object.fromEntries(
                    [...new FormData(e.currentTarget)].map(([k, v]) => [k, Number(v)]),
                  );
                  run(() => post("/rules/" + s.id, values));
                }}
              >
                {Object.entries({
                  step: "slot_minutes",
                  notice: "notice_minutes",
                  days: "advance_days",
                  grace: "grace_minutes",
                }).map(([name, k]) => (
                  <label key={k}>
                    {k.replaceAll("_", " ")}{" "}
                    <input required name={name} type="number" defaultValue={s[k]} />
                  </label>
                ))}
                <small>Slot minutes 5, 10, 15, 20, 30 or 60. Grace 10–15 minutes.</small>
                <button disabled={busy}>Save rules</button>
              </form>
            </details>
            <details>
              <summary>Reception access</summary>
              <p>Allow selected staff to register walk-ins for this salon.</p>
              {data.delegates
                ?.filter((x) => x.shop_id === s.id)
                .map((x) => (
                  <label className="block" key={x.id}>
                    <input
                      type="checkbox"
                      disabled={busy}
                      checked={x.reception}
                      onChange={() =>
                        run(() => post("/reception/" + s.id + "/" + x.id + "/" + !x.reception))
                      }
                    />{" "}
                    {x.display_name}
                  </label>
                ))}
            </details>
            <WalkIn scope={data.queueScope} shop={s.id} refresh={() => reload((n) => n + 1)} />
            <label>
              <input
                type="checkbox"
                checked={s.instant}
                disabled={busy}
                onChange={() => run(() => post("/policy/" + s.id + "/" + !s.instant))}
              />{" "}
              Automatically approve new bookings
            </label>
          </section>
        ))}
      {!book && (
        <section className={card}>
          <input
            placeholder="Search service, chair, barber or reference"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
          <input
            aria-label="Calendar date"
            type="date"
            value={day}
            onChange={(e) => setDay(e.target.value)}
          />
          <button onClick={() => setDay(dateKey(now))}>Today</button>
          <select
            aria-label="Filter appointments"
            value={status}
            onChange={(e) => setStatus(e.target.value)}
          >
            <option value="">All appointments</option>
            {[
              "Past",
              "Upcoming",
              "CONFIRMED",
              "REQUESTED",
              "PAY",
              "CHECKED_IN",
              "IN_PROGRESS",
              "CANCELLED",
              "NO_SHOW",
              "DONE",
              "EXPIRED",
              "DECLINED",
            ].map((x) => (
              <option key={x}>{x}</option>
            ))}
          </select>
        </section>
      )}
      {!book && rows?.length === 0 && <p>No appointments yet.</p>}
      {!book &&
        rows?.map((v) => {
          const action = (key, title, fn = () => post("/" + v.id + "/" + key)) => (
            <button disabled={busy} className={button} onClick={() => run(fn)}>
              {title}
            </button>
          );
          const pending = ["PAY", "REQUESTED"].includes(v.state);
          const expired = pending && Date.parse(v.deadline) <= now;
          const future = Date.parse(v.starts) > Date.now();
          return (
            <article key={v.id} className={card}>
              <strong>
                {v.salon} · {expired ? "Expired" : labels[v.state] || v.state}
              </strong>
              <p>
                {v.treatment} · ₹{v.price} · {v.barber} · Chair {v.seat}
              </p>
              <p>
                {when(v.starts)}
                <br />
                Ref {v.id.slice(0, 8)}
              </p>
              {v.guest && (
                <p>
                  {v.guest} {v.group_id && " · Group " + v.group_id.slice(0, 8)}
                </p>
              )}
              {v.notes && <p>{v.notes}</p>}
              {v.state === "CONFIRMED" && (
                <p>Due at salon ₹{(v.price - (v.additional ? 0 : v.token / 100)).toFixed(2)}</p>
              )}
              {pending && (
                <p>
                  Deadline {when(v.deadline)} ·{" "}
                  {Math.max(0, Math.ceil((Date.parse(v.deadline) - now) / 1000))} seconds left
                </p>
              )}
              {v.paid && (
                <p>
                  ₹{v.token / 100} test payment captured{" "}
                  {["EXPIRED", "CANCELLED"].includes(v.state) && "· Refund review required"}
                </p>
              )}
              <div className="flex flex-wrap gap-2">
                {owner && !expired && !v.group_id && v.state === "REQUESTED" && (
                  <>
                    {action("approve", "Approve")}
                    {action("decline", "Decline", () => {
                      const reason = window.prompt("Reason for declining");
                      if (reason) return post("/" + v.id + "/decline", { reason });
                    })}
                  </>
                )}
                {!owner &&
                  !staff &&
                  !v.group_id &&
                  !expired &&
                  v.state === "PAY" &&
                  action("order", "Pay ₹" + v.token / 100 + " · Test", () => pay(v.id))}
                {!owner &&
                  !staff &&
                  v.ordered &&
                  !v.paid &&
                  action("sync", "Check payment", () => sync(v.id))}
                {!staff &&
                  !v.group_id &&
                  future &&
                  (pending || v.state === "CONFIRMED") &&
                  action("cancel", "Cancel", () => {
                    if (
                      window.confirm(
                        "Cancel appointment? Captured fees will enter refund processing.",
                      )
                    )
                      return post("/" + v.id + (owner ? "/stop" : "/cancel"));
                  })}
                {(owner || staff) && v.state === "CONFIRMED" && action("checkin", "Check in")}
                {owner && v.state === "CONFIRMED" && !future && action("noshow", "No show")}
                {(owner || staff) && v.state === "CHECKED_IN" && action("start", "Start service")}
                {(owner || staff) &&
                  v.state === "IN_PROGRESS" &&
                  action("finish", "Complete service")}
                {v.timeline && (
                  <details>
                    <summary>Appointment timeline</summary>
                    <p>{v.timeline}</p>
                  </details>
                )}
                <p>
                  {v.source} {v.method} · {v.payment_status || (v.paid ? "Captured" : "")}
                </p>
                {!owner && !staff && (
                  <Link to={"/booking/" + v.slug + "/services"}>Book again</Link>
                )}
                {v.refund && <p>Refund · {v.refund}</p>}
                {!staff &&
                  !v.group_id &&
                  future &&
                  !v.grouped &&
                  ["REQUESTED", "CONFIRMED"].includes(v.state) && (
                    <>
                      <button className={button} disabled={busy} onClick={() => setMove(v.id)}>
                        {owner ? "Suggest another time" : "Reschedule"}
                      </button>
                      {move === v.id && (
                        <dialog open className="relative rounded-lg p-3">
                          <form
                            onSubmit={(e) => {
                              e.preventDefault();
                              const time = new Date(
                                e.currentTarget.elements.targetTime.value + ":00+05:30",
                              ).toISOString();
                              run(async () => {
                                await post("/" + v.id + (owner ? "/propose" : "/reschedule"), {
                                  time,
                                });
                                setMove(null);
                              });
                            }}
                          >
                            <label>
                              New time (IST)
                              <input required name="targetTime" type="datetime-local" />
                            </label>
                            <button disabled={busy} className={button}>
                              Submit
                            </button>
                            <button type="button" onClick={() => setMove(null)}>
                              Close
                            </button>
                          </form>
                        </dialog>
                      )}
                      {v.proposed && <p>Suggested {when(v.proposed)}</p>}
                      {v.proposed && !owner && (
                        <>
                          {action("acceptProposal", "Accept time")}
                          {action("rejectProposal", "Keep original")}
                        </>
                      )}
                    </>
                  )}
                {v.estimate && <p>Expected finish {when(v.estimate)}</p>}
                {(owner || staff) &&
                  ["CONFIRMED", "CHECKED_IN", "IN_PROGRESS"].includes(v.state) &&
                  action("delay", "Report delay", () => {
                    const minutes = Number(
                      window.prompt("Additional minutes after scheduled finish"),
                    );
                    if (minutes > 0)
                      return post("/" + v.id + "/delay", {
                        time: new Date(Date.parse(v.finishes) + minutes * 60000).toISOString(),
                      });
                  })}
                {v.reason && <p>{v.reason}</p>}
              </div>
            </article>
          );
        })}
    </main>
  );
}
