// The three-step booking flow (services -> time -> review) and the confirmation page.

import { useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Check, Plus, ArrowRight, ArrowLeft, Clock, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Photo, Empty, ErrorState, StatusBadge } from "@/components/shared/ui";
import { useStore, useCommand } from "@/lib/api/hooks";
import { api } from "@/lib/api/client";
import { currentUser, availability, dayHours, describeDay } from "@/mocks/engine";
import { dataMode, nextDate, money, formatDate, formatTime } from "@/config/brand";

function buildStepUrl(shopId, step, opts = {}) {
  const params = new URLSearchParams();
  if (opts.services) params.set("services", opts.services);
  if (opts.staff) params.set("staff", String(opts.staff));
  if (opts.date) params.set("date", opts.date);
  if (opts.start) params.set("start", opts.start);
  const qs = params.toString();
  return `/booking/${shopId}/${step}${qs ? `?${qs}` : ""}`;
}

// The booking flow. `step` says which of the three steps is showing.
export function Wizard({ step }) {
  const params = useParams();
  const [searchParams] = useSearchParams();
  const shopId = Number(params.shopId);

  const initialServices = (searchParams.get("services") ?? "")
    .split(",")
    .map(Number)
    .filter(Boolean);
  const initialStaff = searchParams.get("staff") ? Number(searchParams.get("staff")) : null;
  const initialDate = searchParams.get("date") || nextDate(1);
  const initialStart = searchParams.get("start") || "";

  const state = useStore();
  const cmd = useCommand();
  const nav = useNavigate();

  const [selected, setSelected] = useState(initialServices);
  const [staff, setStaff] = useState(initialStaff);
  const [date, setDate] = useState(initialDate);
  const [start, setStart] = useState(initialStart);
  const [consent, setConsent] = useState(false);

  // A one-time id so a double click cannot create two bookings.
  const [intent] = useState(() => crypto.randomUUID());

  const remoteShop = useQuery({
    queryKey: ["shop", shopId],
    queryFn: () => api.shop(shopId),
    enabled: dataMode === "mock" && !state && Number.isFinite(shopId),
    staleTime: 60000,
  });

  const shop = state ? state.shops.find((x) => x.id === shopId) : remoteShop.data;
  const services = shop?.services.filter((x) => x.active && selected.includes(x.id)) ?? [];
  const eligible = state
    ? state.staff.filter(
        (x) =>
          x.shopId === shopId && x.active && services.every((v) => x.serviceIds.includes(v.id)),
      )
    : [];

  // Ask for the free times whenever the services, date or stylist change.
  const slots = useQuery({
    queryKey: ["availability", shopId, selected, date, staff],
    queryFn: () => api.slots(shopId, selected, date, staff),
    enabled: dataMode === "mock" && step === "slot" && !!services.length,
    staleTime: 0,
  });

  if (!state && remoteShop.isPending) {
    return (
      <div className="booking-layout">
        <div className="skeleton-card" />
      </div>
    );
  }

  if (dataMode === "http") {
    return (
      <div className="booking-layout">
        <Empty
          title="Online booking is not available yet"
          description="You can explore salon services and team profiles. Appointment booking is unavailable."
          action={
            <Button asChild>
              <Link to={`/shops/${params.shopId}`}>Return to salon details</Link>
            </Button>
          }
        />
      </div>
    );
  }

  if (!shop || shop.approval !== "APPROVED" || shop.operational !== "ACTIVE") {
    return (
      <div className="booking-layout">
        <Empty
          title="Booking is unavailable"
          description="Only approved, active salons can accept appointments."
          action={
            <Button asChild>
              <Link to="/shops">Explore salons</Link>
            </Button>
          }
        />
      </div>
    );
  }

  const nextOpts = { services: selected.join(","), staff, date, start };
  const user = state ? currentUser(state) : null;
  const stepIndex = step === "services" ? 0 : step === "slot" ? 1 : 2;
  const weekDays = Array.from({ length: Math.min(7, shop.window) }, (_, i) => nextDate(i));

  async function next() {
    if (step === "services") {
      if (!user) {
        const backPath = buildStepUrl(shopId, "services", {
          services: selected.join(","),
          staff,
        });
        nav(`/login?next=${encodeURIComponent(backPath)}`);
        return;
      }
      if (user.role !== "CUSTOMER") {
        nav("/403");
        return;
      }
      nav(buildStepUrl(shopId, "slot", nextOpts));
    } else if (step === "slot") {
      nav(buildStepUrl(shopId, "review", nextOpts));
    } else {
      try {
        await cmd.mutateAsync({
          kind: "book",
          shopId,
          serviceIds: selected,
          staffId: staff,
          startAt: start,
          intent,
        });
        nav(`/booking/confirmation/${intent}`);
      } catch {
        nav(buildStepUrl(shopId, "slot", { ...nextOpts, start: "" }));
      }
    }
  }

  return (
    <div className="booking-layout" data-step={step}>
      <div className="breadcrumbs">
        <Link to={`/shops/${shopId}`}>
          <ArrowLeft size={13} /> Back to salon
        </Link>
      </div>
      <div className="wizard-steps">
        {["services", "slot", "review"].map((x, i) => {
          const canJumpBack = i < stepIndex;
          const label = ["Services", "Date & time", "Review & book"][i];
          if (canJumpBack) {
            return (
              <Link key={x} to={buildStepUrl(shopId, x, nextOpts)} className="hover:text-primary">
                <b>{i + 1}</b>
                {label}
              </Link>
            );
          }
          return (
            <span key={x} className={step === x ? "active" : ""}>
              <b>{i + 1}</b>
              {label}
            </span>
          );
        })}
      </div>
      <div className="wizard-body">
        <main>
          <h1>
            {step === "services"
              ? "A little time for you"
              : step === "slot"
                ? "Find your perfect time"
                : "One last look"}
          </h1>
          <p className="intro">
            {step === "services"
              ? "Choose one or more services. One stylist will look after your full appointment."
              : step === "slot"
                ? "Available times are in India Standard Time."
                : "Your appointment is almost ready. In this demo, you pay the salon directly."}
          </p>
          {/* ===== Step: Services ===== */}
          {step === "services" && (
            <div className="service-list">
              {shop.services
                .filter((x) => x.active)
                .map((v) => (
                  <div
                    className={`service-row ${selected.includes(v.id) ? "selected" : ""}`}
                    key={v.id}
                  >
                    <div>
                      <h3>{v.name}</h3>
                      <p>
                        {v.minutes} min · {v.category}
                      </p>
                    </div>
                    <div className="flex items-center gap-4">
                      <span className="service-price">{money(v.price)}</span>
                      <Button
                        variant={selected.includes(v.id) ? "default" : "outline"}
                        size="icon"
                        className="min-h-[44px] min-w-[44px]"
                        aria-label={`${selected.includes(v.id) ? "Remove" : "Add"} ${v.name}`}
                        onClick={() =>
                          setSelected((a) =>
                            a.includes(v.id) ? a.filter((x) => x !== v.id) : [...a, v.id],
                          )
                        }
                      >
                        {selected.includes(v.id) ? <Check /> : <Plus />}
                      </Button>
                    </div>
                  </div>
                ))}
            </div>
          )}
          {/* ===== Step: Pick a time ===== */}
          {step === "slot" && (
            <>
              <h2 className="text-sm font-semibold mb-3">Who’s looking after you?</h2>
              <div className="stylist-grid">
                <button
                  type="button"
                  className={`stylist-card ${staff === null ? "selected" : ""}`}
                  onClick={() => {
                    setStaff(null);
                    setStart("");
                  }}
                >
                  <div className="initials">All</div>
                  <div>
                    <strong className="text-xs block">Any available</strong>
                    <span className="text-[11px] text-muted-foreground">
                      {eligible.length} eligible stylists
                    </span>
                  </div>
                </button>
                {eligible.map((st) => (
                  <button
                    type="button"
                    key={st.id}
                    className={`stylist-card ${staff === st.id ? "selected" : ""}`}
                    onClick={() => {
                      setStaff(st.id);
                      setStart("");
                    }}
                  >
                    <div className="initials">
                      {st.name
                        .split(" ")
                        .map((x) => x[0])
                        .join("")}
                    </div>
                    <div>
                      <strong className="text-xs block">{st.name}</strong>
                      <span className="text-[11px] text-muted-foreground">
                        {describeDay(dayHours(st, date))}
                      </span>
                    </div>
                  </button>
                ))}
              </div>
              <div className="flex justify-between gap-3 items-center mt-6">
                <h2 className="text-sm font-semibold">Choose a day</h2>
                <input
                  aria-label="Appointment date"
                  className="form-input max-w-40"
                  type="date"
                  min={nextDate(0)}
                  max={nextDate(shop.window - 1)}
                  value={date}
                  onChange={(e) => {
                    setDate(e.target.value);
                    setStart("");
                  }}
                />
              </div>
              <div className="date-strip">
                {weekDays.map((d) => {
                  const dayCount =
                    state && services.length
                      ? availability(state, shopId, selected, d, staff).length
                      : null;
                  return (
                    <Button
                      className="date-button"
                      key={d}
                      variant={date === d ? "default" : "outline"}
                      onClick={() => {
                        setDate(d);
                        setStart("");
                      }}
                    >
                      <span>
                        {new Date(`${d}T12:00:00+05:30`).toLocaleDateString("en-IN", {
                          weekday: "short",
                        })}
                      </span>
                      <strong>{d.split("-")[2]}</strong>
                      {dayCount !== null && (
                        <small className="date-meta">
                          {dayCount > 0 ? `${dayCount} open` : "Closed"}
                        </small>
                      )}
                    </Button>
                  );
                })}
              </div>
              {slots.isPending ? (
                <p className="notice-box">Finding available times…</p>
              ) : slots.error ? (
                <ErrorState error={slots.error} retry={() => void slots.refetch()} />
              ) : !slots.data?.length ? (
                <Empty
                  title="No time slots available"
                  description="Try another day, a different stylist, or fewer services."
                />
              ) : (
                ["Morning", "Afternoon", "Evening"].map((group, i) => {
                  const rows = slots.data.filter((v) => {
                    const h = Number(
                      new Intl.DateTimeFormat("en-US", {
                        timeZone: "Asia/Kolkata",
                        hour: "2-digit",
                        hourCycle: "h23",
                      }).format(new Date(v.startAt)),
                    );
                    return i === 0 ? h < 12 : i === 1 ? h >= 12 && h < 17 : h >= 17;
                  });
                  return rows.length ? (
                    <div key={group} className="slot-group">
                      <h3>
                        {group}{" "}
                        <span className="text-muted-foreground font-normal">
                          · {rows.length} {rows.length === 1 ? "slot" : "slots"}
                        </span>
                      </h3>
                      <div className="slot-grid">
                        {rows.map((v) => (
                          <Button
                            key={v.startAt}
                            variant={start === v.startAt ? "default" : "outline"}
                            onClick={() => setStart(v.startAt)}
                          >
                            {formatTime(v.startAt)}
                          </Button>
                        ))}
                      </div>
                    </div>
                  ) : null;
                })
              )}
            </>
          )}
          {/* ===== Step: Review and confirm ===== */}
          {step === "review" && (
            <>
              <div className="record-row">
                <div>
                  <h3>{shop.name}</h3>
                  <p>{shop.address}</p>
                  <p className="mt-3">
                    {start ? formatDate(start) : "No date selected"} ·{" "}
                    {start ? formatTime(start) : "Choose a time"}
                  </p>
                  <p>
                    {staff ? eligible.find((x) => x.id === staff)?.name : "Any available stylist"}
                  </p>
                </div>
                <Button asChild variant="outline" size="sm" className="min-h-[44px]">
                  <Link to={buildStepUrl(shopId, "slot", nextOpts)}>Edit time</Link>
                </Button>
              </div>
              <div className="notice-box mt-5">
                {shop.autoConfirm
                  ? "This salon confirms available appointments automatically."
                  : "This salon reviews requests. Your time is held for up to 15 minutes while approval is pending."}{" "}
                No money is collected online.
              </div>
              <label className="filter-option mt-5">
                <input
                  type="checkbox"
                  checked={consent}
                  onChange={(e) => setConsent(e.target.checked)}
                />
                I acknowledge the cancellation policy and pay-at-shop terms.
              </label>
            </>
          )}
          {selected.length > 0 && state && !eligible.length && (
            <p className="notice-box mt-4">
              No single stylist can provide all these services. Please change your selection.
            </p>
          )}
          {step !== "review" &&
            ((step === "services" && services.length > 0 && (!state || eligible.length > 0)) ||
              (step === "slot" && !!start)) && (
              <div className="mobile-inline-book" aria-label="Step summary">
                <div>
                  <strong className="block text-sm font-semibold tabular-nums">
                    {step === "slot" && start
                      ? formatTime(start)
                      : `${services.length} ${services.length === 1 ? "service" : "services"}`}{" "}
                    · {money(services.reduce((a, v) => a + v.price, 0))}
                  </strong>
                  <span className="text-xs text-muted-foreground tabular-nums">
                    {services.reduce((a, v) => a + v.minutes, 0)} min · Pay at shop
                  </span>
                </div>
                <Button
                  type="button"
                  className="min-h-[44px] shrink-0"
                  disabled={cmd.isPending}
                  onClick={() => void next()}
                >
                  Continue
                  <ArrowRight />
                </Button>
              </div>
            )}
        </main>
        <aside className="booking-summary">
          <div className="flex items-center gap-3 mb-5">
            <div className="w-16 h-16 rounded overflow-hidden shrink-0">
              <Photo shop={shop} />
            </div>
            <div>
              <h3 className="text-sm font-semibold">{shop.name}</h3>
              <p className="text-xs text-muted-foreground mt-1">{shop.area}</p>
            </div>
          </div>
          <h2>Your appointment</h2>
          {services.map((v) => (
            <div className="summary-line items-center" key={v.id}>
              <span className="flex items-center gap-1.5">
                {step === "services" && (
                  <button
                    type="button"
                    aria-label={`Remove ${v.name} from summary`}
                    className="text-muted-foreground hover:text-destructive"
                    onClick={() => setSelected((a) => a.filter((x) => x !== v.id))}
                  >
                    <X size={12} />
                  </button>
                )}
                {v.name}
              </span>
              <span>{money(v.price)}</span>
            </div>
          ))}
          <div className="summary-line">
            <span>Duration</span>
            <span>{services.reduce((a, v) => a + v.minutes, 0)} min</span>
          </div>
          {start && (
            <div className="summary-line">
              <span>{formatDate(start)}</span>
              <span>{formatTime(start)}</span>
            </div>
          )}
          <div className="summary-line summary-total">
            <span>Total</span>
            <span>{money(services.reduce((a, v) => a + v.price, 0))}</span>
          </div>
          <Button
            className="w-full mt-5 min-h-[48px]"
            onClick={() => void next()}
            disabled={
              cmd.isPending ||
              !services.length ||
              (state ? !eligible.length : false) ||
              (step === "slot" && !start) ||
              (step === "review" && (!consent || !start))
            }
          >
            {cmd.isPending ? "Submitting…" : step === "review" ? "Confirm appointment" : "Continue"}
            <ArrowRight />
          </Button>
          <div className="summary-note">
            <Clock size={14} />
            <span>
              Pay at shop · All prices in INR.
              <br />
              Your final total is stored with the booking.
            </span>
          </div>
        </aside>
      </div>
    </div>
  );
}

// The 'you are booked' page with the check-in code.
export function Confirmation() {
  const { bookingId: id } = useParams();
  const s = useStore();
  const u = s ? currentUser(s) : null;
  const b = s?.bookings.find((x) => x.id === id && x.customerId === u?.id);
  const shop = s?.shops.find((x) => x.id === b?.shopId);

  if (!b || !shop) {
    return (
      <div className="booking-layout">
        <Empty
          title="Appointment not found"
          description="Sign in with the customer who made this appointment."
        />
      </div>
    );
  }

  return (
    <div className="booking-layout max-w-xl">
      <div className="eyebrow">A little time, reserved</div>
      <h1 className="text-3xl font-semibold mb-4">
        {b.status === "AWAITING_APPROVAL"
          ? "Your request is with the salon"
          : "You’re on the calendar"}
      </h1>
      <StatusBadge value={b.status} />
      <div className="workspace-section">
        <h2 className="data-title">{shop.name}</h2>
        <p className="text-sm text-muted-foreground">{shop.address}</p>
        <div className="summary-line mt-5">
          <span>When</span>
          <strong>
            {formatDate(b.startAt)} · {formatTime(b.startAt)}
          </strong>
        </div>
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
        <p className="text-xs text-muted-foreground mt-4">
          Reference GG-{b.id.slice(0, 8).toUpperCase()}
        </p>
        {b.status === "CONFIRMED" && (
          <div className="notice-box mt-4">
            Your check-in code<div className="checkin-code">{b.code}</div>Show this at the salon.
            This is an appointment summary, not a paid invoice.
          </div>
        )}
        <div className="flex flex-wrap gap-3 mt-6">
          <Button asChild className="min-h-[44px]">
            <Link to={`/account/bookings/${id}`}>View appointment</Link>
          </Button>
          <Button asChild variant="outline" className="min-h-[44px]">
            <Link to="/shops">Back to explore</Link>
          </Button>
        </div>
      </div>
    </div>
  );
}
