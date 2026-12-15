// The staff member's area: today's agenda, leave requests and profile.

import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Field, Empty, StatusBadge, Confirm } from "@/components/shared/ui";
import { useStore, useCommand } from "@/lib/api/hooks";
import { currentUser, overlap, terminal } from "@/mocks/engine";
import { dataMode, nextDate, formatDate, indiaDate } from "@/config/brand";
import { Workspace } from "./layout";
import { BookingRow, visibleBookings } from "./appointment";

// All three staff screens; `view` picks which one is showing.
export function StaffPage({ view }) {
  const s = useStore();
  const cmd = useCommand();

  const [date, setDate] = useState(nextDate(1));
  const [end, setEnd] = useState(nextDate(1));
  const [reason, setReason] = useState("");
  const [name, setName] = useState("");
  const [saved, setSaved] = useState(false);

  const u = s ? currentUser(s) : null;
  if (!s || !u) return null;

  if (dataMode === "http") {
    return (
      <Workspace>
        <div className="workspace-header">
          <div>
            <div className="eyebrow">Staff workspace</div>
            <h1>
              {view === "dashboard"
                ? "Your agenda"
                : view === "leave"
                  ? "Leave requests"
                  : "Staff profile"}
            </h1>
          </div>
        </div>
        <p className="notice-box">
          Staff assignments, appointments, leave requests, and staff profiles are not available from
          the connected backend API yet.
        </p>
      </Workspace>
    );
  }

  const person = s.staff.find((x) => x.id === u.staffId);
  const shop = s.shops.find((x) => x.id === person?.shopId);
  const bookings = visibleBookings(s);
  const todayList = bookings.filter((b) => indiaDate(new Date(b.startAt)) === indiaDate());
  const startAt = `${date}T00:00:00+05:30`;
  const endAt = `${end}T23:59:00+05:30`;

  const conflicts = bookings.filter(
    (b) => !terminal.includes(b.status) && overlap(startAt, endAt, b.startAt, b.occupiedEnd),
  );

  return (
    <Workspace>
      <div className="workspace-header">
        <div>
          <div className="eyebrow">{shop?.name} · Staff workspace</div>
          <h1>
            {view === "dashboard"
              ? `Your day, ${u.name.split(" ")[0]}`
              : view === "leave"
                ? "Make room for some time off"
                : "Your staff profile"}
          </h1>
          <p>
            {formatDate(new Date().toISOString())} ·{" "}
            {bookings.filter((b) => !terminal.includes(b.status)).length} active assigned
            appointments
          </p>
        </div>
      </div>
      {/* ===== Screen: Overview ===== */}
      {view === "dashboard" &&
        (() => {
          const activeList = bookings.filter((b) => !terminal.includes(b.status));
          const checkedOrActive = bookings.filter((b) =>
            ["CHECKED_IN", "IN_SERVICE"].includes(b.status),
          );
          const completedCount = bookings.filter((b) => b.status === "COMPLETED").length;

          return (
            <>
              <div className="stats dashboard-stats" aria-label="Staff agenda summary">
                <div className="stat">
                  <p>Today’s visits</p>
                  <strong className="tabular-nums">{todayList.length}</strong>
                  <span className="stat-sub">Scheduled for today</span>
                </div>
                <div className={`stat ${checkedOrActive.length > 0 ? "stat-highlight" : ""}`}>
                  <p>In chair / waiting</p>
                  <strong className="tabular-nums">{checkedOrActive.length}</strong>
                  <span className="stat-sub">Checked in or in service</span>
                </div>
                <div className="stat">
                  <p>Upcoming assigned</p>
                  <strong className="tabular-nums">{activeList.length}</strong>
                  <span className="stat-sub">Total active queue</span>
                </div>
                <div className="stat">
                  <p>Completed</p>
                  <strong className="tabular-nums">{completedCount}</strong>
                  <span className="stat-sub">Finished services</span>
                </div>
              </div>
              <h2 className="data-title">Today ({todayList.length})</h2>
              {todayList.map((b) => (
                <BookingRow key={b.id} booking={b} state={s} />
              ))}
              {!todayList.length && (
                <Empty
                  title="No appointments today"
                  description="Assigned bookings will appear here after a customer books or an owner creates a walk-in."
                />
              )}
              <h2 className="data-title mt-8">Upcoming &amp; recent appointments</h2>
              {bookings
                .filter((b) => indiaDate(new Date(b.startAt)) !== indiaDate())
                .map((b) => (
                  <BookingRow key={b.id} booking={b} state={s} />
                ))}
            </>
          );
        })()}
      {/* ===== Screen: Leave requests ===== */}
      {view === "leave" && person && shop && (
        <div className="two-col">
          <form
            className="form-grid self-start"
            onSubmit={async (e) => {
              e.preventDefault();
              try {
                await cmd.mutateAsync({
                  kind: "block",
                  block: {
                    id: crypto.randomUUID(),
                    shopId: shop.id,
                    staffId: person.id,
                    startAt,
                    endAt,
                    reason,
                    status: "PENDING",
                  },
                });
                setReason("");
                setSaved(true);
              } catch {
                /* Error toast. */
              }
            }}
          >
            <Field label="From date">
              <input
                className="form-input"
                type="date"
                required
                min={nextDate(0)}
                value={date}
                onChange={(e) => setDate(e.target.value)}
              />
            </Field>
            <Field label="Through date">
              <input
                className="form-input"
                type="date"
                required
                min={date}
                value={end}
                onChange={(e) => setEnd(e.target.value)}
              />
            </Field>
            <Field label="Reason">
              <textarea
                className="form-input"
                required
                value={reason}
                onChange={(e) => setReason(e.target.value)}
              />
            </Field>
            <p className="notice-box">
              {conflicts.length} appointment conflict(s). The owner must resolve conflicts before
              approving. Existing bookings will not be silently moved or cancelled.
            </p>
            {conflicts.map((b) => (
              <BookingRow key={b.id} booking={b} state={s} />
            ))}
            <Button disabled={cmd.isPending}>Request leave</Button>
            {saved && (
              <p className="notice-box">Request saved as pending for your owner to review.</p>
            )}
          </form>
          <section>
            <h2 className="data-title">Your requests</h2>
            {s.blocks
              .filter((x) => x.staffId === u.staffId)
              .map((b) => (
                <div className="record-row mb-3" key={b.id}>
                  <div>
                    <h3>{b.reason}</h3>
                    <p>
                      {formatDate(b.startAt)}–{formatDate(b.endAt)}
                    </p>
                  </div>
                  <div className="record-actions">
                    <StatusBadge value={b.status} />
                    {b.status === "PENDING" && (
                      <Confirm
                        title="Withdraw this request?"
                        description="Your owner will no longer see this leave request."
                        onConfirm={() => cmd.mutateAsync({ kind: "removeBlock", id: b.id })}
                      >
                        Withdraw
                      </Confirm>
                    )}
                  </div>
                </div>
              ))}
            {!s.blocks.some((x) => x.staffId === u.staffId) && (
              <Empty
                title="No leave requests"
                description="Your requested dates and decisions will appear here."
              />
            )}
          </section>
        </div>
      )}
      {/* ===== Screen: Profile ===== */}
      {view === "profile" && (
        <div className="two-col">
          <form
            className="form-grid self-start"
            onSubmit={async (e) => {
              e.preventDefault();
              try {
                await cmd.mutateAsync({
                  kind: "profile",
                  name: name || u.name,
                  phone: u.phone,
                  preferences: u.preferences,
                });
                setSaved(true);
              } catch {
                /* Error toast. */
              }
            }}
          >
            <Field label="Display name">
              <input
                className="form-input"
                required
                value={name || u.name}
                onChange={(e) => setName(e.target.value)}
              />
            </Field>
            <Field label="Email">
              <input className="form-input" disabled value={u.email} />
            </Field>
            <Field label="Assigned salon">
              <input className="form-input" disabled value={shop?.name ?? "Not assigned"} />
            </Field>
            <Button disabled={cmd.isPending}>Save profile</Button>
            {saved && <p className="notice-box">Your profile is saved.</p>}
          </form>
          <section>
            <h2 className="data-title">Your assigned services</h2>
            {shop?.services
              .filter((x) => person?.serviceIds.includes(x.id))
              .map((v) => (
                <div className="record-row mb-3" key={v.id}>
                  <div>
                    <h3>{v.name}</h3>
                    <p>
                      {v.category} · {v.minutes} minutes
                    </p>
                  </div>
                </div>
              ))}
          </section>
        </div>
      )}
    </Workspace>
  );
}
