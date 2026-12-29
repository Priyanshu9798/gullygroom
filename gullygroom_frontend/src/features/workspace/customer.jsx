import { SavedList } from "@/SavedList";
import { Sessions } from "./AccessControls";
// The customer's area: quick re-book, appointments, saved favorites, profile, notifications and support.

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { request } from "@/lib/api/client";
import MediaEditor from "@/features/media/MediaEditor";
import { Link, useNavigate } from "react-router-dom";
import { toast } from "sonner";
import {
  CalendarClock,
  Heart,
  MapPin,
  Scissors,
  RotateCcw,
  ArrowRight,
  Bell,
  BellRing,
  MessageSquare,
  KeyRound,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { Field, Empty, StatusBadge, Confirm, Photo } from "@/components/shared/ui";
import { ShopCard } from "@/features/public/catalog";
import { useStore, useCommand } from "@/lib/api/hooks";
import { useFavorites } from "@/lib/favourites";
import { useLiveNow } from "@/lib/utils";
import {
  currentUser,
  terminal,
  availability,
  shopDistance,
  shopOpenSummary,
  normalizeReminder,
} from "@/mocks/engine";
import { formatDate, formatTime, money, nextDate, brand, dataMode } from "@/config/brand";
import { Workspace } from "./layout";
import { visibleBookings } from "./visibleBookings";
import { BookingRow } from "./appointment";
import { NotificationPreferences } from "./NotificationPreferences";

// Computes up to 3 upcoming one-tap open slots for a past visit.
function findQuickSlots(state, shop, serviceIds, preferredStaffId) {
  const daysToCheck = Math.min(shop.window || 7, 5);
  const collect = (staffFilter) => {
    const found = [];
    for (let offset = 0; offset < daysToCheck && found.length < 3; offset += 1) {
      const day = nextDate(offset);
      const dayLabel = offset === 0 ? "Today" : offset === 1 ? "Tomorrow" : formatDate(day);
      const daySlots = availability(state, shop.id, serviceIds, day, staffFilter);
      for (const slot of daySlots) {
        if (found.length >= 3) break;
        const staffId =
          staffFilter && slot.eligibleStaffIds.includes(staffFilter)
            ? staffFilter
            : slot.eligibleStaffIds[0];
        if (!staffId) continue;
        const stylist = state.staff.find((st) => st.id === staffId);
        found.push({
          day,
          dayLabel,
          startAt: slot.startAt,
          staffId,
          staffName: stylist?.name || "Available stylist",
        });
      }
    }
    return found;
  };

  if (preferredStaffId) {
    const withPreferred = collect(preferredStaffId);
    if (withPreferred.length) return { slots: withPreferred, usedPreferred: true };
  }
  return { slots: collect(null), usedPreferred: false };
}

// One-tap re-book card for a previously completed haircut or visit.
function QuickRebookCard({ booking, state }) {
  const nav = useNavigate();
  const cmd = useCommand();
  const [slotIndex, setSlotIndex] = useState(0);
  const [busy, setBusy] = useState(false);

  const shop = state.shops.find((x) => x.id === booking.shopId);
  if (!shop || shop.approval !== "APPROVED" || shop.operational !== "ACTIVE") {
    return null;
  }

  const activeServices = booking.services
    .map((old) => shop.services.find((sv) => sv.id === old.id && sv.active))
    .filter(Boolean);

  if (!activeServices.length) return null;

  const serviceIds = activeServices.map((x) => x.id);
  const preferredStaff = state.staff.find(
    (st) =>
      st.id === booking.staffId &&
      st.shopId === shop.id &&
      st.active &&
      activeServices.every((sv) => st.serviceIds.includes(sv.id)),
  );

  const { slots } = findQuickSlots(state, shop, serviceIds, preferredStaff?.id ?? null);
  const safeIndex = slotIndex < slots.length ? slotIndex : 0;
  const chosenSlot = slots[safeIndex] ?? null;

  const totalPrice = activeServices.reduce((sum, x) => sum + x.price, 0);
  const totalMinutes = activeServices.reduce((sum, x) => sum + x.minutes, 0);

  const customizeUrl = `/booking/${shop.id}/slot?services=${serviceIds.join(",")}${
    preferredStaff ? `&staff=${preferredStaff.id}` : ""
  }`;

  async function handleOneTapBook() {
    if (!chosenSlot || busy) return;
    setBusy(true);
    const intent = crypto.randomUUID();
    try {
      await cmd.mutateAsync({
        kind: "book",
        shopId: shop.id,
        serviceIds,
        staffId: chosenSlot.staffId,
        startAt: chosenSlot.startAt,
        intent,
      });
      toast.success(`Re-booked at ${shop.name} for ${chosenSlot.dayLabel}`);
      nav(`/booking/confirmation/${intent}`);
    } catch {
      /* Mutation displays error toast. */
    } finally {
      setBusy(false);
    }
  }

  return (
    <article className="quick-rebook-card">
      <div className="quick-rebook-top">
        <Link to={`/shops/${shop.id}`} className="quick-rebook-thumb" aria-label={shop.name}>
          <Photo shop={shop} />
        </Link>
        <div className="quick-rebook-info">
          <p className="quick-rebook-kicker">
            Last visit {formatDate(booking.startAt)} ·{" "}
            {chosenSlot?.staffName || preferredStaff?.name || "Salon team"}
          </p>
          <h3>
            <Link to={`/shops/${shop.id}`}>{shop.name}</Link>
          </h3>
          <p className="quick-rebook-services">
            {activeServices.map((x) => x.name).join(" + ")} ·{" "}
            <span className="tabular-nums">{totalMinutes} min</span> ·{" "}
            <strong className="tabular-nums">{money(totalPrice)}</strong>
          </p>
        </div>
      </div>

      {slots.length > 0 ? (
        <>
          <div
            className="quick-slot-picker"
            role="group"
            aria-label={`Quick slots for ${shop.name}`}
          >
            {slots.map((slot, idx) => (
              <button
                key={slot.startAt}
                type="button"
                className={`quick-slot-btn ${idx === safeIndex ? "active" : ""}`}
                aria-pressed={idx === safeIndex}
                onClick={() => setSlotIndex(idx)}
              >
                <span>{slot.dayLabel}</span>
                <strong className="tabular-nums">{formatTime(slot.startAt)}</strong>
              </button>
            ))}
          </div>
          <div className="quick-rebook-actions">
            <Button
              type="button"
              className="min-h-[44px] flex-1"
              disabled={busy || cmd.isPending}
              onClick={handleOneTapBook}
            >
              <CalendarClock size={16} />
              {busy
                ? "Scheduling…"
                : `Book in 1 tap · ${chosenSlot.dayLabel}, ${formatTime(chosenSlot.startAt)}`}
            </Button>
            <Button asChild variant="outline" className="min-h-[44px]">
              <Link to={customizeUrl}>Other times</Link>
            </Button>
          </div>
        </>
      ) : (
        <div className="quick-rebook-actions">
          <Button asChild variant="outline" className="min-h-[44px] flex-1">
            <Link to={customizeUrl}>
              Check upcoming schedule <ArrowRight size={14} />
            </Link>
          </Button>
        </div>
      )}
    </article>
  );
}

const LEAD_OPTIONS = [
  { minutes: 30, label: "30 min before" },
  { minutes: 60, label: "1 hour before" },
  { minutes: 120, label: "2 hours before" },
  { minutes: 1440, label: "1 day before" },
];

const CHANNEL_OPTIONS = [
  { id: "PUSH", label: "Push", icon: Bell },
  { id: "SMS", label: "SMS", icon: MessageSquare },
  { id: "BOTH", label: "Push & SMS", icon: BellRing },
  { id: "OFF", label: "Off", icon: null },
];

function formatChannelLabel(channel) {
  if (channel === "BOTH") return "Push & SMS";
  if (channel === "SMS") return "SMS";
  if (channel === "PUSH") return "Push";
  return "Off";
}

function UpcomingReminderCard({ booking, state, user, pushPermission, onRequestPush }) {
  const cmd = useCommand();
  const rem = normalizeReminder(booking, user);
  const shop = state.shops.find((x) => x.id === booking.shopId);

  const [pendingChannel, setPendingChannel] = useState(null);
  const [phone, setPhone] = useState(() => rem.phone || user.phone || "");
  const [busy, setBusy] = useState(false);

  const activeChannel = pendingChannel ?? rem.channel;
  const needsSms = activeChannel === "SMS" || activeChannel === "BOTH";

  async function saveReminder(nextChannel, nextLead = rem.leadMinutes, nextPhone = phone) {
    setBusy(true);
    try {
      await cmd.mutateAsync({
        kind: "bookingReminder",
        bookingId: booking.id,
        enabled: nextChannel !== "OFF",
        channel: nextChannel,
        leadMinutes: Number(nextLead),
        phone: nextPhone,
      });
      setPendingChannel(null);
      if (nextChannel === "OFF") {
        toast.success(`Reminder turned off for ${shop?.name || "appointment"}`);
      } else {
        toast.success(`${formatChannelLabel(nextChannel)} reminder saved`);
      }
      if (
        (nextChannel === "PUSH" || nextChannel === "BOTH") &&
        pushPermission === "default" &&
        onRequestPush
      ) {
        void onRequestPush();
      }
    } catch {
      /* Error toast handled by useCommand. */
    } finally {
      setBusy(false);
    }
  }

  function handleChannelClick(nextChannel) {
    if (nextChannel === "SMS" || nextChannel === "BOTH") {
      if (phone.replace(/\D/g, "").length < 10) {
        setPendingChannel(nextChannel);
        return;
      }
    }
    void saveReminder(nextChannel, rem.leadMinutes, phone);
  }

  async function handleTestReminder() {
    const channelToSend = activeChannel === "OFF" ? "PUSH" : activeChannel;
    if (
      (channelToSend === "SMS" || channelToSend === "BOTH") &&
      phone.replace(/\D/g, "").length < 10
    ) {
      setPendingChannel(channelToSend);
      toast.error("Enter a valid 10-digit mobile number to send an SMS reminder.");
      return;
    }
    setBusy(true);
    try {
      await cmd.mutateAsync({
        kind: "sendTestReminder",
        bookingId: booking.id,
        channel: channelToSend,
        phone,
      });
      setPendingChannel(null);
      const serviceText = booking.services.map((x) => x.name).join(" + ");
      if (
        (channelToSend === "PUSH" || channelToSend === "BOTH") &&
        typeof window !== "undefined" &&
        "Notification" in window &&
        window.Notification.permission === "granted"
      ) {
        new window.Notification(`${shop?.name || "Salon"} reminder`, {
          body: `${serviceText} on ${formatDate(booking.startAt)} at ${formatTime(booking.startAt)}`,
        });
      }
      toast.success(
        `${formatChannelLabel(channelToSend)} reminder sent for ${shop?.name || "your visit"}`,
      );
    } catch {
      /* Error toast handled by useCommand. */
    } finally {
      setBusy(false);
    }
  }

  return (
    <article className="reminder-card">
      <div className="reminder-card-top">
        <div className="min-w-0 flex-1">
          <p className="quick-rebook-kicker">
            <span className="tabular-nums">
              {formatDate(booking.startAt)} · {formatTime(booking.startAt)}
            </span>{" "}
            · {booking.services.map((x) => x.name).join(" + ")}
          </p>
          <h3 className="text-sm font-bold truncate">
            <Link to={`/account/bookings/${booking.id}`}>{shop?.name}</Link>
          </h3>
          <p className="text-xs text-muted-foreground mt-1">
            {rem.status === "OFF"
              ? "Reminders paused for this visit"
              : rem.status === "SENT" && rem.lastSentAt
                ? `${formatChannelLabel(rem.lastChannel || rem.channel)} reminder sent · ${formatTime(rem.lastSentAt)}`
                : `${formatChannelLabel(rem.channel)} scheduled for ${formatDate(rem.scheduledFor)} at ${formatTime(rem.scheduledFor)}`}
          </p>
        </div>
        <StatusBadge value={booking.status} />
      </div>

      <div className="reminder-controls">
        <div
          className="reminder-channel-group"
          role="group"
          aria-label={`Reminder channel for ${shop?.name || "appointment"}`}
        >
          {CHANNEL_OPTIONS.map((opt) => {
            const Icon = opt.icon;
            const active = activeChannel === opt.id;
            return (
              <button
                key={opt.id}
                type="button"
                disabled={busy}
                aria-pressed={active}
                className={`reminder-channel-btn ${active ? "active" : ""}`}
                onClick={() => handleChannelClick(opt.id)}
              >
                {Icon && <Icon size={13} />}
                <span>{opt.label}</span>
              </button>
            );
          })}
        </div>

        <select
          className="form-input reminder-lead-select"
          aria-label={`Reminder timing for ${shop?.name || "appointment"}`}
          disabled={busy || activeChannel === "OFF"}
          value={rem.leadMinutes}
          onChange={(e) =>
            void saveReminder(
              activeChannel === "OFF" ? "PUSH" : activeChannel,
              Number(e.target.value),
              phone,
            )
          }
        >
          {LEAD_OPTIONS.map((opt) => (
            <option key={opt.minutes} value={opt.minutes}>
              {opt.label}
            </option>
          ))}
        </select>
      </div>

      {needsSms && (
        <form
          className="reminder-sms-form"
          onSubmit={(e) => {
            e.preventDefault();
            void saveReminder(activeChannel, rem.leadMinutes, phone);
          }}
        >
          <input
            type="tel"
            className="form-input"
            aria-label={`SMS mobile number for ${shop?.name || "appointment"}`}
            placeholder="10-digit mobile (e.g. +91 98260 11223)"
            value={phone}
            onChange={(e) => setPhone(e.target.value)}
          />
          <Button
            type="submit"
            variant="outline"
            className="min-h-[44px]"
            disabled={busy || cmd.isPending}
          >
            Save SMS
          </Button>
        </form>
      )}

      <div className="reminder-card-actions">
        <Button
          type="button"
          variant="outline"
          size="sm"
          className="min-h-[40px]"
          disabled={busy || cmd.isPending}
          onClick={handleTestReminder}
        >
          <BellRing size={14} />
          Send test reminder
        </Button>
        <Button asChild variant="link" size="sm" className="min-h-[40px] px-2">
          <Link to={`/account/bookings/${booking.id}`}>Appointment details</Link>
        </Button>
      </div>
    </article>
  );
}

function UpcomingRemindersSection({ state, user, bookings }) {
  const cmd = useCommand();
  const [pushPermission, setPushPermission] = useState(() =>
    typeof window !== "undefined" && "Notification" in window
      ? window.Notification.permission
      : "unsupported",
  );

  const upcoming = [...bookings]
    .filter((b) => !terminal.includes(b.status))
    .sort((a, b) => new Date(a.startAt).getTime() - new Date(b.startAt).getTime());

  const defaultChannel =
    user.reminderSettings?.channel ?? (user.preferences === false ? "OFF" : "PUSH");
  const defaultLead = Number(user.reminderSettings?.leadMinutes ?? 120);

  async function requestPushPermission() {
    if (typeof window === "undefined" || !("Notification" in window)) return;
    try {
      const result = await window.Notification.requestPermission();
      setPushPermission(result);
      if (result === "granted") {
        toast.success("Browser push notifications enabled");
      }
    } catch {
      /* Ignore permission errors in embedded frames. */
    }
  }

  return (
    <section className="reminders-section" aria-labelledby="reminders-heading">
      <div className="quick-rebook-head">
        <div>
          <h2 id="reminders-heading" className="data-title mb-1">
            Appointment Reminders
          </h2>
          <p className="text-xs text-muted-foreground">
            Choose SMS or browser push alerts before your upcoming visits.{" "}
            <span>
              Browser push:{" "}
              {pushPermission === "granted"
                ? "Enabled"
                : pushPermission === "denied"
                  ? "Blocked in browser"
                  : pushPermission === "default"
                    ? "Ready to enable"
                    : "In-app active"}
            </span>
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {pushPermission === "default" && (
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="min-h-[40px]"
              onClick={requestPushPermission}
            >
              <Bell size={14} /> Enable browser push
            </Button>
          )}
          <select
            className="form-input reminder-default-select"
            aria-label="Default reminder channel"
            value={defaultChannel}
            disabled={cmd.isPending}
            onChange={async (e) => {
              const next = e.target.value;
              if ((next === "SMS" || next === "BOTH") && !user.phone) {
                toast.info("Enter your mobile number on an upcoming card below to activate SMS.");
                return;
              }
              try {
                await cmd.mutateAsync({
                  kind: "reminderSettings",
                  channel: next,
                  leadMinutes: defaultLead,
                  phone: user.phone || "",
                });
                toast.success(`Default reminders set to ${formatChannelLabel(next)}`);
              } catch {
                /* Handled by hook. */
              }
            }}
          >
            <option value="PUSH">Default: Push alerts</option>
            <option value="SMS">Default: SMS alerts</option>
            <option value="BOTH">Default: Push &amp; SMS</option>
            <option value="OFF">Default: Reminders off</option>
          </select>
        </div>
      </div>

      {upcoming.length > 0 ? (
        <div className="reminders-list">
          {upcoming.map((b) => (
            <UpcomingReminderCard
              key={b.id}
              booking={b}
              state={state}
              user={user}
              pushPermission={pushPermission}
              onRequestPush={requestPushPermission}
            />
          ))}
        </div>
      ) : (
        <div className="quick-rebook-empty">
          <Bell size={20} className="text-primary shrink-0" />
          <div className="flex-1">
            <h3 className="text-sm font-semibold">No upcoming appointments to remind</h3>
            <p className="text-xs text-muted-foreground">
              Once you book a salon visit, SMS and push reminder controls appear automatically here.
            </p>
          </div>
          <Button asChild variant="outline" size="sm" className="min-h-[40px]">
            <Link to="/shops">Book a visit</Link>
          </Button>
        </div>
      )}
    </section>
  );
}

// Customer workspace screens; `view` selects appointments, favorites, profile, notifications, or support.
export function Account({ view }) {
  const s = useStore();
  const cmd = useCommand();
  const now = useLiveNow();
  const { favorites, toggleFavorite } = useFavorites();

  const [tab, setTab] = useState("Upcoming");
  const [name, setName] = useState("");
  const [prefs, setPrefs] = useState(null);
  const [saved, setSaved] = useState(false);
  const [current, setCurrent] = useState("");
  const [password, setPassword] = useState("");
  const [mobile, setMobile] = useState("");
  const [currentPasswordForMobile, setCurrentPasswordForMobile] = useState("");
  const [mobileOtp, setMobileOtp] = useState("");
  const [mobileSent, setMobileSent] = useState(false);
  const [subject, setSubject] = useState("");
  const [category, setCategory] = useState("Appointment");
  const [description, setDescription] = useState("");
  const [related, setRelated] = useState("");

  const u = s ? currentUser(s) : null;
  const referral = useQuery({
    queryKey: ["customer-referral"],
    enabled: dataMode === "http" && view === "profile" && u?.role === "CUSTOMER",
    queryFn: () => request("/referrals/me"),
  });
  const notices = useQuery({
    queryKey: ["http-notifications"],
    enabled: dataMode === "http" && view === "notifications" && u?.role === "CUSTOMER",
    queryFn: () => request("/notifications"),
  });
  const markRead = async (id) => {
    await request(id === "all" ? "/notifications/read-all" : `/notifications/${id}/read`, {
      method: "POST",
    });
    await notices.refetch();
  };
  if (!s || !u) return null;

  const titles = {
    bookings: "Your grooming space",
    favorites: "Saved favorites",
    profile: "A little about you",
    notifications: "Your notifications",
    support: "How can we help?",
  };

  if (dataMode === "http" && ["bookings", "support"].includes(view)) {
    const unavailable = {
      bookings:
        "Appointment booking and customer booking history are not available in the connected backend API yet.",
      notifications:
        "Customer notification history is not available in the connected backend API yet.",
      support:
        "Support tickets and account deletion requests are not available in the connected backend API yet.",
    };
    return (
      <Workspace>
        <div className="workspace-header">
          <div>
            <div className="eyebrow">Customer workspace</div>
            <h1>{titles[view]}</h1>
          </div>
        </div>
        <p className="notice-box">{unavailable[view]}</p>
        {view === "bookings" && (
          <p>
            <Link className="text-primary font-semibold" to="/shops">
              Explore salons
            </Link>
          </p>
        )}
      </Workspace>
    );
  }

  if (dataMode === "http" && view === "favorites") {
    return (
      <Workspace>
        <div className="workspace-header">
          <div>
            <div className="eyebrow">Customer workspace</div>
            <h1>{titles[view]}</h1>
          </div>
        </div>
        <SavedList />
      </Workspace>
    );
  }

  const allBookings = visibleBookings(s);
  const tabCounts = {
    Upcoming: allBookings.filter((x) => !terminal.includes(x.status)).length,
    Past: allBookings.filter((x) => x.status === "COMPLETED").length,
    Cancelled: allBookings.filter((x) =>
      ["CANCELLED", "REJECTED", "NO_SHOW", "EXPIRED"].includes(x.status),
    ).length,
  };

  const records = allBookings.filter((x) =>
    tab === "Upcoming"
      ? !terminal.includes(x.status)
      : tab === "Cancelled"
        ? ["CANCELLED", "REJECTED", "NO_SHOW", "EXPIRED"].includes(x.status)
        : x.status === "COMPLETED",
  );

  // Deduplicated past completed visits (haircuts prioritized first) for Quick Re-book.
  const pastRebooks = (() => {
    const completed = [...allBookings]
      .filter((x) => x.status === "COMPLETED")
      .sort((a, b) => {
        const aHair = a.services.some((sv) => sv.category === "Haircut") ? 1 : 0;
        const bHair = b.services.some((sv) => sv.category === "Haircut") ? 1 : 0;
        if (aHair !== bHair) return bHair - aHair;
        return new Date(b.startAt).getTime() - new Date(a.startAt).getTime();
      });

    const seen = new Set();
    const list = [];
    for (const b of completed) {
      const shop = s.shops.find((x) => x.id === b.shopId);
      if (!shop || shop.approval !== "APPROVED" || shop.operational !== "ACTIVE") continue;
      const serviceKey = b.services
        .map((x) => x.id)
        .sort((a, c) => a - c)
        .join(",");
      const key = `${b.shopId}:${serviceKey}`;
      if (seen.has(key)) continue;
      seen.add(key);
      list.push(b);
      if (list.length >= 4) break;
    }
    return list;
  })();

  const upcomingVisits = [...allBookings]
    .filter((x) => !terminal.includes(x.status))
    .sort((a, b) => new Date(a.startAt).getTime() - new Date(b.startAt).getTime());
  const nextVisit = upcomingVisits[0] ?? null;
  const nextShop = nextVisit ? s.shops.find((x) => x.id === nextVisit.shopId) : null;
  const nextStaff = nextVisit ? s.staff.find((x) => x.id === nextVisit.staffId) : null;
  const nextReminder = nextVisit ? normalizeReminder(nextVisit, u) : null;
  const listRecords =
    tab === "Upcoming" && nextVisit && nextShop
      ? records.filter((booking) => booking.id !== nextVisit.id)
      : records;

  const savedShops = favorites
    .map((id) =>
      s.shops.find(
        (x) => x.id === id && x.approval === "APPROVED" && x.operational !== "SUSPENDED",
      ),
    )
    .filter(Boolean);

  return (
    <Workspace>
      <div className="workspace-header">
        <div>
          <div className="eyebrow">Your time, well spent</div>
          <h1>{titles[view]}</h1>
          <p>
            {view === "bookings"
              ? "Manage your appointments and favourite salons."
              : view === "favorites"
                ? "Your bookmarked barber shops and studios for faster booking."
                : view === "support"
                  ? "Send a support ticket and track its resolution here."
                  : "Keep everything just the way you like it."}
          </p>
        </div>
        {view === "bookings" && (
          <Button asChild>
            <Link to="/shops">Find a salon</Link>
          </Button>
        )}
        {view === "favorites" && (
          <Button asChild variant="outline">
            <Link to="/shops">Explore more salons</Link>
          </Button>
        )}
      </div>

      {/* ===== Screen: Appointments, Overview & Quick Re-book ===== */}
      {view === "bookings" && (
        <>
          {nextVisit && nextShop && (
            <section className="next-visit-spotlight" aria-label="Next appointment spotlight">
              <div className="next-visit-main">
                <Link
                  to={`/shops/${nextShop.id}`}
                  className="next-visit-thumb"
                  aria-label={nextShop.name}
                >
                  <Photo shop={nextShop} />
                </Link>
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2 mb-1.5">
                    <span className="eyebrow m-0">Next appointment</span>
                    <StatusBadge value={nextVisit.status} />
                  </div>
                  <h2 className="next-visit-title">
                    <Link to={`/account/bookings/${nextVisit.id}`}>{nextShop.name}</Link>
                  </h2>
                  <p className="next-visit-meta tabular-nums">
                    {formatDate(nextVisit.startAt)} at {formatTime(nextVisit.startAt)} ·{" "}
                    {nextShop.area}
                  </p>
                  <p className="next-visit-services">
                    {nextVisit.services.map((x) => x.name).join(" + ")} ·{" "}
                    {nextStaff?.name || "Salon stylist"} ·{" "}
                    <strong className="tabular-nums">{money(nextVisit.total)}</strong>
                  </p>
                  {nextReminder && nextReminder.status !== "OFF" && (
                    <p className="next-visit-reminder-note">
                      <BellRing size={13} className="text-primary shrink-0" />
                      <span>
                        {formatChannelLabel(nextReminder.channel)} reminder active (
                        {nextReminder.leadMinutes >= 1440
                          ? "1 day before"
                          : nextReminder.leadMinutes >= 60
                            ? `${nextReminder.leadMinutes / 60}h before`
                            : `${nextReminder.leadMinutes}m before`}
                        )
                      </span>
                    </p>
                  )}
                </div>
              </div>
              <div className="next-visit-side">
                {(nextVisit.status === "CONFIRMED" || nextVisit.status === "CHECKED_IN") &&
                  nextVisit.code && (
                    <div className="checkin-pin-box">
                      <span className="checkin-pin-label">
                        <KeyRound size={12} /> Check-in PIN
                      </span>
                      <strong className="checkin-pin-code tabular-nums">{nextVisit.code}</strong>
                    </div>
                  )}
                <Button asChild className="min-h-[42px] w-full sm:w-auto">
                  <Link to={`/account/bookings/${nextVisit.id}`}>
                    View visit pass <ArrowRight size={14} />
                  </Link>
                </Button>
              </div>
            </section>
          )}

          {(!nextVisit || !nextShop) && (
            <section className="dashboard-discovery" aria-labelledby="next-look-title">
              <div>
                <h2 id="next-look-title">Ready for your next fresh look?</h2>
                <p>Discover a salon and choose a time that works for you.</p>
              </div>
              <Button asChild>
                <Link to="/shops">Explore salons</Link>
              </Button>
            </section>
          )}

          <section className="dashboard-section">
            <div className="stats dashboard-stats" aria-label="Appointment summary">
              <div className="stat">
                <p>Upcoming visits</p>
                <strong className="tabular-nums">{tabCounts.Upcoming}</strong>
                <span className="stat-sub">
                  {tabCounts.Upcoming === 1
                    ? "1 active booking"
                    : `${tabCounts.Upcoming} active bookings`}
                </span>
              </div>
              <div className="stat">
                <p>Next slot</p>
                <strong className="tabular-nums text-[22px]">
                  {nextVisit ? formatTime(nextVisit.startAt) : "Open"}
                </strong>
                <span className="stat-sub">
                  {nextVisit ? formatDate(nextVisit.startAt) : "Ready when you are"}
                </span>
              </div>
              <div className="stat">
                <p>Completed visits</p>
                <strong className="tabular-nums">{tabCounts.Past}</strong>
                <span className="stat-sub">
                  {pastRebooks.length ? `${pastRebooks.length} ready to re-book` : "History saved"}
                </span>
              </div>
              <Link to="/account/favorites" className="stat stat-link">
                <p>Saved salons</p>
                <strong className="tabular-nums">{savedShops.length}</strong>
                <span className="stat-sub text-primary font-semibold">Open favorites →</span>
              </Link>
            </div>
          </section>

          <section className="quick-rebook-section" aria-labelledby="quick-rebook-heading">
            <div className="quick-rebook-head">
              <div>
                <h2 id="quick-rebook-heading" className="data-title mb-1">
                  Quick Re-book
                </h2>
                <p className="text-xs text-muted-foreground">
                  Past haircuts and favorite visits with one-tap appointment scheduling.
                </p>
              </div>
              {pastRebooks.length > 0 && (
                <span className="text-xs text-muted-foreground tabular-nums">
                  {pastRebooks.length} recent {pastRebooks.length === 1 ? "visit" : "visits"}
                </span>
              )}
            </div>
            {pastRebooks.length > 0 ? (
              <div className="quick-rebook-grid">
                {pastRebooks.map((b) => (
                  <QuickRebookCard key={b.id} booking={b} state={s} />
                ))}
              </div>
            ) : (
              <div className="quick-rebook-empty">
                <Scissors size={20} className="text-primary shrink-0" />
                <div className="flex-1">
                  <h3 className="text-sm font-semibold">No completed haircuts yet</h3>
                  <p className="text-xs text-muted-foreground">
                    Once you complete a haircut, your stylist and services appear here for one-tap
                    re-booking.
                  </p>
                </div>
                <Button asChild variant="outline" size="sm" className="min-h-[40px]">
                  <Link to="/shops">
                    <RotateCcw size={14} /> Browse salons
                  </Link>
                </Button>
              </div>
            )}
          </section>

          <UpcomingRemindersSection state={s} user={u} bookings={allBookings} />

          <div className="tabs-row" role="group" aria-label="Booking history filters">
            {["Upcoming", "Past", "Cancelled"].map((v) => (
              <Button
                key={v}
                aria-pressed={tab === v}
                variant={tab === v ? "default" : "outline"}
                onClick={() => setTab(v)}
              >
                {v} ({tabCounts[v]})
              </Button>
            ))}
          </div>
          {listRecords.length ? (
            listRecords.map((b) => <BookingRow booking={b} state={s} key={b.id} />)
          ) : tab === "Upcoming" && nextVisit && nextShop ? (
            <p className="notice-box">Your next appointment is shown above.</p>
          ) : (
            <Empty
              title={tab === "Upcoming" ? "Your calendar is open" : "No appointments in this view"}
              description="Find a salon and reserve a little time for yourself."
              action={
                <Button asChild variant="outline">
                  <Link to="/shops">Explore salons</Link>
                </Button>
              }
            />
          )}
          <section className="dashboard-section" aria-labelledby="dashboard-saved-title">
            <div className="flex flex-wrap items-center justify-between gap-3 mb-4">
              <h2 className="data-title" id="dashboard-saved-title">
                Your saved salons
              </h2>
              <Link to="/account/favorites" className="text-primary font-semibold">
                View all saved salons
              </Link>
            </div>
            {savedShops.length ? (
              <div className="shop-grid">
                {savedShops.slice(0, 2).map((shop) => (
                  <ShopCard key={shop.id} shop={shop} />
                ))}
              </div>
            ) : (
              <p className="notice-box">
                Save salons you like while exploring.{" "}
                <Link to="/shops" className="text-primary font-semibold">
                  Explore salons
                </Link>
              </p>
            )}
          </section>
        </>
      )}

      {/* ===== Screen: Saved Favorites ===== */}
      {view === "favorites" && (
        <>
          {savedShops.length > 0 ? (
            <>
              <div className="flex flex-wrap items-center justify-between gap-2 mb-5 text-xs text-muted-foreground">
                <span className="tabular-nums">
                  {savedShops.length} saved barber {savedShops.length === 1 ? "shop" : "shops"} in{" "}
                  {brand.city}
                </span>
                <Link to="/shops" className="text-primary font-semibold hover:underline">
                  Add more from explore →
                </Link>
              </div>
              <div className="shop-grid">
                {savedShops.map((shop) => (
                  <ShopCard key={shop.id} shop={shop} />
                ))}
              </div>
            </>
          ) : (
            <Empty
              title="No saved favorites yet"
              description="Tap the heart icon on any barber shop while exploring to bookmark it here for quick booking."
              action={
                <Button asChild>
                  <Link to="/shops">Explore barber shops</Link>
                </Button>
              }
            />
          )}
        </>
      )}

      {/* ===== Screen: Profile ===== */}
      {view === "profile" && (
        <>
          {dataMode === "http" && <Sessions />}
          {dataMode === "http" && u.role === "CUSTOMER" && (
            <MediaEditor key={u.id} title="Profile photo" kind="AVATAR" target={u.id} />
          )}
          {dataMode === "http" && u.role === "CUSTOMER" && (
            <section className="notice-box mb-5" aria-labelledby="referral-title">
              <h2 id="referral-title" className="text-lg font-semibold">
                Invite a friend
              </h2>
              {referral.isLoading ? (
                <p role="status">Loading your referral code…</p>
              ) : referral.isError ? (
                <p role="alert">
                  Your referral code is unavailable right now. Retry by refreshing this page.
                </p>
              ) : (
                <>
                  <p className="mt-1">
                    Share your code. A referral becomes eligible only after your friend completes a
                    genuine booking and the dispute window passes.
                  </p>
                  <div className="mt-3 flex flex-wrap items-center gap-3">
                    <output className="rounded-lg border bg-card px-4 py-2 font-mono text-lg font-semibold tracking-wider">
                      {referral.data.code}
                    </output>
                    <Button
                      type="button"
                      variant="outline"
                      onClick={() => void navigator.clipboard?.writeText(referral.data.code)}
                    >
                      Copy code
                    </Button>
                  </div>
                  {!referral.data.rewardConfigured && (
                    <p className="mt-2 text-sm">
                      Referral reward terms are awaiting approved configuration.
                    </p>
                  )}
                </>
              )}
            </section>
          )}
          <div className="two-col">
            <form
              className="form-grid"
              onSubmit={async (e) => {
                e.preventDefault();
                try {
                  await cmd.mutateAsync({
                    kind: "profile",
                    name: name || u.name,
                    preferences: prefs ?? u.preferences,
                    phone: mobile || u.phone,
                    reminderChannel: prefs === null ? u.reminderChannel : undefined,
                    reminderLeadMinutes: u.reminderLeadMinutes,
                  });
                  setSaved(true);
                } catch {
                  /* Error toast. */
                }
              }}
            >
              <Field label="Full name">
                <input
                  className="form-input"
                  required
                  value={name || u.name}
                  onChange={(e) => setName(e.target.value)}
                />
              </Field>
              <Field label="Email address">
                <input className="form-input" disabled value={u.email} />
              </Field>
              <Field
                label="Mobile number for optional verification"
                hint={
                  dataMode === "http"
                    ? u.mobileVerified
                      ? "Verified mobile number"
                      : "SMS verification is optional"
                    : "Local demo phone field"
                }
              >
                <input
                  className="form-input"
                  type="tel"
                  inputMode="tel"
                  placeholder="+91 98765 43210"
                  value={mobile || u.phone || ""}
                  onChange={(e) => setMobile(e.target.value)}
                />
              </Field>
              {dataMode === "http" && (
                <div className="form-grid">
                  {u.mobileVerified && (
                    <p className="notice-box" role="status">
                      Your mobile number is verified.
                    </p>
                  )}
                  {u.mobileVerified && mobile && mobile !== u.phone && (
                    <Field label="Current password">
                      <input
                        className="form-input"
                        type="password"
                        autoComplete="current-password"
                        value={currentPasswordForMobile}
                        onChange={(e) => setCurrentPasswordForMobile(e.target.value)}
                      />
                    </Field>
                  )}
                  <Button
                    type="button"
                    variant="outline"
                    disabled={cmd.isPending || !(mobile || u.phone)}
                    onClick={async () => {
                      try {
                        await cmd.mutateAsync({
                          kind: "sendMobileOtp",
                          mobile: mobile || u.phone,
                          currentPassword: currentPasswordForMobile,
                        });
                        setMobileSent(true);
                      } catch {
                        /* Mutation presents error. */
                      }
                    }}
                  >
                    {mobileSent ? "Resend SMS OTP" : "Send SMS OTP"}
                  </Button>
                  {mobileSent && (
                    <>
                      <Field label="6-digit SMS code">
                        <input
                          className="form-input"
                          inputMode="numeric"
                          pattern="[0-9]{6}"
                          maxLength={6}
                          value={mobileOtp}
                          onChange={(e) => setMobileOtp(e.target.value)}
                        />
                      </Field>
                      <Button
                        type="button"
                        disabled={cmd.isPending || mobileOtp.length !== 6}
                        onClick={async () => {
                          try {
                            await cmd.mutateAsync({
                              kind: "verifyMobileOtp",
                              mobile: mobile || u.phone,
                              otp: mobileOtp,
                            });
                            setMobileSent(false);
                            setMobileOtp("");
                          } catch {
                            /* Mutation presents error. */
                          }
                        }}
                      >
                        Verify mobile
                      </Button>
                    </>
                  )}
                </div>
              )}
              <label className="filter-option">
                <input
                  type="checkbox"
                  checked={prefs ?? u.preferences}
                  onChange={(e) => setPrefs(e.target.checked)}
                />
                Appointment notifications
              </label>
              <Button disabled={cmd.isPending}>Save profile</Button>
              {saved && (
                <p className="notice-box" role="status">
                  Your profile has been saved.
                </p>
              )}
              {dataMode === "mock" ? (
                <Confirm
                  title="Request account deletion?"
                  description="A deletion request will be recorded as a support ticket. Your account is not deleted immediately."
                  onConfirm={(reason) =>
                    cmd.mutateAsync({
                      kind: "ticket",
                      category: "Account",
                      subject: "Account deletion request",
                      description: reason,
                    })
                  }
                >
                  Request account deletion
                </Confirm>
              ) : (
                <p className="text-xs text-muted-foreground">
                  Account deletion requests are not available in the connected backend API.
                </p>
              )}
            </form>
            <form
              className="form-grid self-start"
              onSubmit={async (e) => {
                e.preventDefault();
                try {
                  await cmd.mutateAsync({ kind: "password", current, password });
                  setCurrent("");
                  setPassword("");
                  setSaved(true);
                } catch {
                  /* Error toast. */
                }
              }}
            >
              <h2 className="data-title">Change password</h2>
              <Field label="Current password">
                <input
                  className="form-input"
                  type="password"
                  required
                  value={current}
                  onChange={(e) => setCurrent(e.target.value)}
                />
              </Field>
              <Field label="New password">
                <input
                  className="form-input"
                  type="password"
                  required
                  minLength={12}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                />
              </Field>
              <Button variant="outline" disabled={cmd.isPending}>
                Update password
              </Button>
            </form>
          </div>

          {u.role === "CUSTOMER" && (
            <NotificationPreferences customerId={u.id} />
          )}
          {u.role === "CUSTOMER" && (
            <section
              className="profile-favorites-panel"
              aria-labelledby="profile-favorites-heading"
            >
              <div className="quick-rebook-head">
                <div>
                  <h2 id="profile-favorites-heading" className="data-title mb-1">
                    Saved Favorites
                  </h2>
                  <p className="text-xs text-muted-foreground tabular-nums">
                    {savedShops.length} bookmarked barber{" "}
                    {savedShops.length === 1 ? "shop" : "shops"}
                  </p>
                </div>
                <Button asChild variant="outline" size="sm" className="min-h-[40px]">
                  <Link to="/account/favorites">
                    <Heart size={14} /> Open Saved Favorites
                  </Link>
                </Button>
              </div>
              {savedShops.length > 0 ? (
                <div className="record-list">
                  {savedShops.slice(0, 3).map((shop) => {
                    const openInfo = shopOpenSummary(shop, now);
                    return (
                      <div className="record-row" key={shop.id}>
                        <div className="flex items-center gap-3 min-w-0">
                          <Link
                            to={`/shops/${shop.id}`}
                            className="quick-rebook-thumb"
                            aria-label={shop.name}
                          >
                            <Photo shop={shop} />
                          </Link>
                          <div className="min-w-0">
                            <h3 className="truncate">
                              <Link to={`/shops/${shop.id}`}>{shop.name}</Link>
                            </h3>
                            <p className="flex flex-wrap items-center gap-1.5">
                              <MapPin size={12} />
                              <span>{shop.area}</span>
                              <span>·</span>
                              <span className="tabular-nums">{shopDistance(shop)} km</span>
                              <span>·</span>
                              <span>{openInfo.badge}</span>
                            </p>
                          </div>
                        </div>
                        <div className="record-actions">
                          <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            className="min-h-[40px]"
                            aria-label={`Remove ${shop.name} from saved`}
                            onClick={() => toggleFavorite(shop.id)}
                          >
                            <Heart size={14} className="text-primary fill-current" />
                            Remove
                          </Button>
                          <Button asChild size="sm" className="min-h-[40px]">
                            <Link to={`/booking/${shop.id}/services`}>Book</Link>
                          </Button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              ) : (
                <div className="quick-rebook-empty">
                  <Heart size={20} className="text-primary shrink-0" />
                  <div className="flex-1">
                    <h3 className="text-sm font-semibold">No bookmarked barber shops yet</h3>
                    <p className="text-xs text-muted-foreground">
                      Tap the heart icon on any salon card to keep your go-to shops handy here.
                    </p>
                  </div>
                  <Button asChild variant="outline" size="sm" className="min-h-[40px]">
                    <Link to="/shops">Browse salons</Link>
                  </Button>
                </div>
              )}
            </section>
          )}
        </>
      )}

      {/* ===== Screen: Notifications ===== */}
      {view === "notifications" && (
        <>
          {dataMode === "http" && (
            <section className="notice-box mb-5" aria-live="polite">
              {notices.isLoading ? (
                <p role="status">Loading notifications…</p>
              ) : notices.isError ? (
                <p role="alert">Notifications are unavailable. Refresh to retry.</p>
              ) : (
                <>
                  <div className="mb-3 flex items-center justify-between text-sm">
                    <span>{notices.data?.unread ?? 0} unread</span>
                    <Button variant="outline" size="sm" onClick={() => markRead("all")}>
                      Mark all read
                    </Button>
                  </div>
                  <div className="grid gap-3">
                    {(notices.data?.rows ?? []).map((n) => (
                      <article className="record-row" key={n.id}>
                        <div>
                          <h3 className="font-semibold">{n.title}</h3>
                          <p>{n.message}</p>
                          <p className="text-xs">
                            {formatDate(n.created)} · {n.read_at ? "Read" : "Unread"}
                          </p>
                        </div>
                        <div className="record-actions">
                          {!n.read_at && (
                            <Button variant="outline" size="sm" onClick={() => markRead(n.id)}>
                              Mark read
                            </Button>
                          )}
                          <Button asChild variant="link">
                            <Link to={n.link}>View booking</Link>
                          </Button>
                        </div>
                      </article>
                    ))}
                  </div>
                  {!notices.data?.rows?.length && (
                    <Empty
                      title="All quiet for now"
                      description="Your appointment updates will appear here."
                    />
                  )}
                </>
              )}
            </section>
          )}
          {dataMode !== "http" && (
            <>
              <div className="flex justify-between mb-5 text-sm">
                <span>{s.notices.filter((n) => n.userId === u.id && !n.read).length} unread</span>
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => cmd.mutate({ kind: "readNotice", id: "all" })}
                >
                  Mark all read
                </Button>
              </div>
              <div className="record-list">
                {s.notices
                  .filter((n) => n.userId === u.id)
                  .map((n) => (
                    <div className="record-row" key={n.id}>
                      <div>
                        <h3>{n.text}</h3>
                        <p>
                          {formatDate(n.date)} · {n.read ? "Read" : "Unread"}
                        </p>
                      </div>
                      <div className="record-actions">
                        <Button
                          variant="outline"
                          size="sm"
                          disabled={n.read}
                          onClick={() => cmd.mutate({ kind: "readNotice", id: n.id })}
                        >
                          Mark read
                        </Button>
                        <Button asChild variant="link">
                          <Link to={`/account/bookings/${n.bookingId}`}>View booking</Link>
                        </Button>
                      </div>
                    </div>
                  ))}
              </div>
              {!s.notices.some((n) => n.userId === u.id) && (
                <Empty
                  title="All quiet for now"
                  description="Your appointment updates will appear here."
                />
              )}
            </>
          )}
        </>
      )}

      {/* ===== Screen: Support ===== */}
      {view === "support" && (
        <div className="two-col">
          <form
            className="form-grid self-start"
            onSubmit={async (e) => {
              e.preventDefault();
              try {
                await cmd.mutateAsync({
                  kind: "ticket",
                  subject,
                  category,
                  description,
                  ...(related ? { bookingId: related } : {}),
                });
                setSubject("");
                setDescription("");
                setRelated("");
              } catch {
                /* Error toast. */
              }
            }}
          >
            <Field label="Category">
              <select
                className="form-input"
                value={category}
                onChange={(e) => setCategory(e.target.value)}
              >
                {["Appointment", "Account", "Salon", "Review report", "Other"].map((v) => (
                  <option key={v}>{v}</option>
                ))}
              </select>
            </Field>
            {allBookings.length > 0 && (
              <Field label="Related appointment (optional)">
                <select
                  className="form-input"
                  value={related}
                  onChange={(e) => setRelated(e.target.value)}
                >
                  <option value="">None</option>
                  {allBookings.slice(0, 30).map((b) => (
                    <option key={b.id} value={b.id}>
                      {s.shops.find((x) => x.id === b.shopId)?.name} · {formatDate(b.startAt)} ·{" "}
                      {b.customerName}
                    </option>
                  ))}
                </select>
              </Field>
            )}
            <Field label="Subject">
              <input
                className="form-input"
                required
                value={subject}
                onChange={(e) => setSubject(e.target.value)}
              />
            </Field>
            <Field label="Tell us what happened">
              <textarea
                className="form-input"
                required
                value={description}
                onChange={(e) => setDescription(e.target.value)}
              />
            </Field>
            <Button disabled={cmd.isPending}>Create ticket</Button>
          </form>
          <section>
            <h2 className="data-title">Your ticket history</h2>
            <div className="record-list">
              {s.tickets
                .filter((t) => t.userId === u.id)
                .map((t) => (
                  <div className="record-row" key={t.id}>
                    <div>
                      <h3>{t.subject}</h3>
                      <p>{t.description}</p>
                      <p className="mt-2">
                        {formatDate(t.date)} · {t.category}
                        {t.bookingId ? " · linked to an appointment" : ""}
                      </p>
                      {t.resolution && (
                        <p className="notice-box mt-3">Resolution: {t.resolution}</p>
                      )}
                    </div>
                    <StatusBadge value={t.status} />
                  </div>
                ))}
            </div>
            {!s.tickets.some((t) => t.userId === u.id) && (
              <Empty
                title="No support tickets"
                description="Your support requests will appear here."
              />
            )}
          </section>
        </div>
      )}
    </Workspace>
  );
}
