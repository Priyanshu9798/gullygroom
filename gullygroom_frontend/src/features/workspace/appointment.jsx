// One appointment: the short row used in lists, and the full detail page with its actions.

import { useState } from "react";
import { Link, useParams } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { Field, Empty, Confirm, Modal, StatusBadge } from "@/components/shared/ui";
import { useStore, useCommand } from "@/lib/api/hooks";
import { currentUser, availability, terminal, normalizeReminder } from "@/mocks/engine";
import { dataMode, formatDate, formatTime, money, nextDate } from "@/config/brand";
import { Workspace } from "./layout";
import { StarPicker } from "@/features/public/reviews";

// The bookings the signed-in user may see: own for customers, own salons for owners, own chair for staff, all for admin.
export function visibleBookings(s) {
  const u = currentUser(s);
  return s.bookings.filter(
    (b) =>
      u?.role === "ADMIN" ||
      (u?.role === "CUSTOMER" && b.customerId === u.id) ||
      (u?.role === "OWNER" && u.shopIds.includes(b.shopId)) ||
      (u?.role === "STAFF" && b.staffId === u.staffId),
  );
}

// One appointment as a row in a list, linking to its detail page.
export function BookingRow({ booking: b, state: s }) {
  const u = currentUser(s);
  const shop = s.shops.find((x) => x.id === b.shopId);
  const base =
    u?.role === "OWNER"
      ? "/owner/bookings"
      : u?.role === "STAFF"
        ? "/staff/bookings"
        : "/account/bookings";

  return (
    <div className="booking-row">
      <div className="booking-time">
        {formatTime(b.startAt)}
        <p className="text-[10px] text-muted-foreground mt-1">{formatDate(b.startAt)}</p>
      </div>
      <div className="booking-info">
        <h3>{u?.role === "CUSTOMER" ? shop?.name : b.customerName}</h3>
        <p>
          {b.services.map((x) => x.name).join(" + ")} · {money(b.total)}
        </p>
      </div>
      <StatusBadge value={b.status} />
      {u?.role !== "ADMIN" && (
        <Button
          variant="outline"
          size="sm"
          className="min-h-[44px] sm:min-h-[36px] ml-auto"
          asChild
        >
          <Link to={`${base}/${b.id}`}>View</Link>
        </Button>
      )}
    </div>
  );
}

// The full appointment page. The buttons shown depend on the role and the current status.
export function Appointment({ id: propId }) {
  const params = useParams();
  const id = propId ?? params.bookingId;

  const s = useStore();
  const cmd = useCommand();

  const [code, setCode] = useState("");
  const [rating, setRating] = useState(5);
  const [text, setText] = useState("");
  const [reschedule, setReschedule] = useState(false);
  const [date, setDate] = useState(nextDate(1));
  const [time, setTime] = useState("");
  const [reassign, setReassign] = useState(false);
  const [staff, setStaff] = useState("");

  const u = s ? currentUser(s) : null;
  const b = s ? visibleBookings(s).find((x) => x.id === id) : null;

  if (dataMode === "http") {
    return (
      <Workspace>
        <p className="notice-box">
          Appointment details and actions are not available from the connected backend API yet.
        </p>
      </Workspace>
    );
  }

  if (!s || !b || !u) {
    return (
      <Workspace>
        <Empty
          title="Appointment not found"
          description="This appointment does not belong to your workspace."
        />
      </Workspace>
    );
  }

  const shop = s.shops.find((x) => x.id === b.shopId);
  const stylist = s.staff.find((x) => x.id === b.staffId);
  const team = u.role === "OWNER" || u.role === "STAFF";
  const active = !terminal.includes(b.status);

  // Ask the rule book to move this appointment to a new status.
  const act = async (status, reason) =>
    cmd.mutateAsync({
      kind: "transition",
      bookingId: id,
      status,
      ...(reason ? { reason } : {}),
      ...(status === "CHECKED_IN" ? { code } : {}),
    });

  // Free times for rescheduling (this appointment's own time is not counted as busy).
  const newSlots = availability(
    s,
    b.shopId,
    b.services.map((x) => x.id),
    date,
    null,
    new Date(),
    b.id,
  );

  // Staff who could take over this appointment.
  const eligible = s.staff.filter(
    (x) =>
      x.shopId === b.shopId && x.active && b.services.every((v) => x.serviceIds.includes(v.id)),
  );

  return (
    <Workspace>
      <div className="workspace-header">
        <div>
          <div className="eyebrow">
            GG-{b.id.slice(0, 8).toUpperCase()} · {b.source.toLowerCase()}
          </div>
          <h1>{shop?.name}</h1>
          <p>
            {formatDate(b.startAt)} · {formatTime(b.startAt)} IST
          </p>
        </div>
        <StatusBadge value={b.status} />
      </div>
      <div className="two-col">
        <section>
          <h2 className="data-title">Appointment details</h2>
          <div className="notice-box">
            {u.role === "CUSTOMER" ? shop?.address : b.customerName}
            <br />
            Stylist: {stylist?.name}
            <br />
            {b.services.reduce((a, v) => a + v.minutes, 0)} minutes
          </div>
          <div className="mt-5">
            {b.services.map((v) => (
              <div className="summary-line" key={v.id}>
                <span>{v.name}</span>
                <span>{money(v.price)}</span>
              </div>
            ))}
            <div className="summary-line summary-total">
              <span>Pay at shop</span>
              <span>{money(b.total)}</span>
            </div>
            <p className="text-xs text-muted-foreground mt-3">
              Stored service prices. No online payment or refund.
            </p>
          </div>
          {u.role === "CUSTOMER" && ["CONFIRMED", "CHECKED_IN"].includes(b.status) && (
            <div className="notice-box mt-5">
              Your check-in code<div className="checkin-code">{b.code}</div>Share it with your
              stylist when you arrive.
            </div>
          )}
          {u.role === "CUSTOMER" && !terminal.includes(b.status) && (
            <div className="notice-box mt-4">
              {(() => {
                const rem = normalizeReminder(b, u);
                if (!rem.enabled) return "Reminders are paused for this visit.";
                return `Reminder: ${rem.channel === "BOTH" ? "Push & SMS" : rem.channel === "SMS" ? "SMS" : "Push notification"} scheduled for ${formatDate(rem.scheduledFor)} at ${formatTime(rem.scheduledFor)}.`;
              })()}{" "}
              <Link to="/account/bookings" className="text-primary font-semibold underline ml-1">
                Manage reminders
              </Link>
            </div>
          )}
          <div className="record-actions mt-6">
            {u.role === "OWNER" && b.status === "AWAITING_APPROVAL" && (
              <>
                <Button disabled={cmd.isPending} onClick={() => void act("CONFIRMED")}>
                  Accept request
                </Button>
                <Confirm
                  title="Reject appointment?"
                  description="The reserved time will become available again."
                  onConfirm={(reason) => act("REJECTED", reason)}
                >
                  Reject
                </Confirm>
              </>
            )}
            {(u.role === "CUSTOMER" || u.role === "OWNER") &&
              ["CONFIRMED", "AWAITING_APPROVAL"].includes(b.status) && (
                <Confirm
                  title="Cancel appointment?"
                  description="No money has been collected online, so there is no online refund. The time will become available again."
                  onConfirm={(reason) => act("CANCELLED", reason)}
                >
                  Cancel appointment
                </Confirm>
              )}
            {u.role === "CUSTOMER" && ["CONFIRMED", "AWAITING_APPROVAL"].includes(b.status) && (
              <Button
                variant="outline"
                disabled={
                  b.reschedules >= 1 || new Date(b.startAt).getTime() - Date.now() < 3 * 3600000
                }
                title="Reschedule once, at least 3 hours ahead"
                onClick={() => setReschedule(true)}
              >
                Reschedule
              </Button>
            )}
            {u.role === "OWNER" && active && (
              <Button variant="outline" onClick={() => setReassign(true)}>
                Reassign staff
              </Button>
            )}
            {team && b.status === "CHECKED_IN" && (
              <Confirm
                title="Start appointment?"
                description="Confirm that the guest is ready and the service is starting."
                onConfirm={() => act("IN_SERVICE")}
              >
                Start service
              </Confirm>
            )}
            {team && b.status === "IN_SERVICE" && (
              <Confirm
                title="Complete appointment?"
                description="Confirm all selected services are finished. This records service completion, not a payment."
                onConfirm={() => act("COMPLETED")}
              >
                Complete service
              </Confirm>
            )}
            {team &&
              b.status === "CONFIRMED" &&
              Date.now() >= new Date(b.startAt).getTime() + 15 * 60000 && (
                <Confirm
                  title="Mark no-show?"
                  description="The 15-minute grace period has passed."
                  onConfirm={(reason) => act("NO_SHOW", reason)}
                >
                  Mark no-show
                </Confirm>
              )}
          </div>
          {team && b.status === "CONFIRMED" && (
            <form
              className="form-grid mt-6"
              onSubmit={async (e) => {
                e.preventDefault();
                try {
                  await act("CHECKED_IN");
                } catch {
                  /* Error toast. */
                }
              }}
            >
              <Field label="Guest check-in code">
                <input
                  className="form-input"
                  required
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                  inputMode="numeric"
                  maxLength={4}
                />
              </Field>
              <Button disabled={cmd.isPending}>Check in guest</Button>
            </form>
          )}
        </section>
        <section>
          <h2 className="data-title">Appointment history</h2>
          <ul className="timeline">
            {b.history.map((h, i) => (
              <li key={i}>
                <p>{h.split("|")[1] ?? h}</p>
                <small className="text-muted-foreground">
                  {h.includes("|") ? formatDate(h.split("|")[0] ?? b.startAt) : ""}
                </small>
              </li>
            ))}
          </ul>
          {u.role === "CUSTOMER" && b.status === "COMPLETED" && !b.reviewed && (
            <form
              className="form-grid workspace-section"
              onSubmit={async (e) => {
                e.preventDefault();
                try {
                  await cmd.mutateAsync({ kind: "review", bookingId: id, rating, text });
                } catch {
                  /* Error toast. */
                }
              }}
            >
              <h2 className="data-title">How was your visit?</h2>
              <Field label="Your rating">
                <StarPicker value={rating} onChange={setRating} />
              </Field>
              <Field label="Your review">
                <textarea
                  className="form-input"
                  required
                  value={text}
                  onChange={(e) => setText(e.target.value)}
                />
              </Field>
              <Button disabled={cmd.isPending}>Submit review</Button>
            </form>
          )}
          {b.reviewed && <p className="notice-box">Your review has been published to the salon.</p>}
        </section>
      </div>
      <Modal
        title="Reschedule appointment"
        description="One change is allowed, at least 3 hours before the appointment. If the new slot is unavailable, your original time stays reserved."
        open={reschedule}
        onClose={() => setReschedule(false)}
      >
        <Field label="New date">
          <input
            className="form-input"
            type="date"
            min={nextDate(0)}
            max={nextDate((shop?.window ?? 7) - 1)}
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              setTime("");
            }}
          />
        </Field>
        <Field label="New time">
          <select className="form-input" value={time} onChange={(e) => setTime(e.target.value)}>
            <option value="">Choose an available time</option>
            {newSlots.map((x) => (
              <option key={x.startAt} value={x.startAt}>
                {formatTime(x.startAt)}
              </option>
            ))}
          </select>
        </Field>
        <Button
          disabled={!time || cmd.isPending}
          onClick={async () => {
            try {
              await cmd.mutateAsync({
                kind: "reschedule",
                bookingId: id,
                startAt: time,
                staffId: null,
              });
              setReschedule(false);
            } catch {
              /* Error toast. */
            }
          }}
        >
          Save new time
        </Button>
      </Modal>
      <Modal
        title="Reassign eligible staff"
        description="Availability is validated again when saving. Existing appointment prices are unchanged."
        open={reassign}
        onClose={() => setReassign(false)}
      >
        <Field label="Stylist">
          <select className="form-input" value={staff} onChange={(e) => setStaff(e.target.value)}>
            <option value="">Choose a team member</option>
            {eligible.map((x) => (
              <option key={x.id} value={x.id}>
                {x.name}
              </option>
            ))}
          </select>
        </Field>
        <Button
          disabled={!staff || cmd.isPending}
          onClick={async () => {
            try {
              await cmd.mutateAsync({ kind: "reassign", bookingId: id, staffId: Number(staff) });
              setReassign(false);
            } catch {
              /* Error toast. */
            }
          }}
        >
          Save assignment
        </Button>
      </Modal>
    </Workspace>
  );
}
