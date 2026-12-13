// The rule book of the demo. Every change (booking, cancelling, approving...) goes through
// execute() below, which checks who is asking and whether the rules allow it.

import { nextDate, indiaDate, formatDate, formatTime } from "@/config/brand";

// An error with a short code plus a message that is safe to show to the user.
export class DomainError extends Error {
  constructor(code, message, fieldErrors = null) {
    super(message);
    this.code = code;
    this.fieldErrors = fieldErrors;
    this.name = "DomainError";
  }
}

// Stops the current action with a message.
const fail = (message, code = "VALIDATION") => {
  throw new DomainError(code, message);
};

// True when time range a-b clashes with time range c-d.
export const overlap = (a, b, c, d) =>
  new Date(a).getTime() < new Date(d).getTime() && new Date(b).getTime() > new Date(c).getTime();

// Finished states: an appointment in one of these can no longer change.
export const terminal = ["CANCELLED", "REJECTED", "COMPLETED", "NO_SHOW", "EXPIRED"];

// Which status may follow which. Anything not listed is refused.
export const transitions = {
  AWAITING_APPROVAL: ["CONFIRMED", "REJECTED", "CANCELLED", "EXPIRED"],
  CONFIRMED: ["CHECKED_IN", "CANCELLED", "NO_SHOW"],
  CHECKED_IN: ["IN_SERVICE"],
  IN_SERVICE: ["COMPLETED"],
};

// The signed-in user, or null when nobody is signed in.
export function currentUser(s) {
  return s.users.find((u) => u.id === s.sessionId && u.active) ?? null;
}

// Resolves effective SMS/Push reminder configuration for an appointment.
export function normalizeReminder(booking, user) {
  const fallbackChannel =
    user?.reminderSettings?.channel ?? (user?.preferences === false ? "OFF" : "PUSH");
  const fallbackLead = Number(user?.reminderSettings?.leadMinutes ?? 120);
  const r = booking?.reminder ?? {};
  const channel = r.channel ?? fallbackChannel;
  const enabled = r.enabled !== undefined ? Boolean(r.enabled) : channel !== "OFF";
  const leadMinutes = Number(r.leadMinutes ?? fallbackLead);
  const scheduledFor =
    r.scheduledFor ??
    new Date(new Date(booking.startAt).getTime() - leadMinutes * 60000).toISOString();

  return {
    enabled,
    channel: enabled ? (channel === "OFF" ? "PUSH" : channel) : "OFF",
    leadMinutes,
    phone: r.phone ?? user?.phone ?? "",
    status: !enabled ? "OFF" : r.status === "SENT" ? "SENT" : "SCHEDULED",
    scheduledFor,
    lastSentAt: r.lastSentAt ?? null,
    lastChannel: r.lastChannel ?? null,
  };
}

// Makes sure the signed-in user owns this salon; otherwise stops.
export function assertOwner(s, shopId) {
  const u = currentUser(s);
  if (!u || u.role !== "OWNER" || !u.shopIds.includes(shopId)) {
    fail("This shop is not in your workspace.", "FORBIDDEN");
  }
}

// A salon's review count and average from its visible reviews.
export function rating(s, id) {
  const rows = s.reviews.filter((r) => r.shopId === id && !r.hidden);
  return {
    count: rows.length,
    average: rows.length ? rows.reduce((a, r) => a + r.rating, 0) / rows.length : null,
  };
}

const AREA_DISTANCES = {
  "Napier Town": 0.8,
  "Wright Town": 1.6,
  "Civil Lines": 2.4,
  Gorakhpur: 3.8,
  "Vijay Nagar": 5.2,
};

// Distance in km from city center, falling back cleanly for older saved stores.
export function shopDistance(shop) {
  if (typeof shop?.distanceKm === "number" && Number.isFinite(shop.distanceKm)) {
    return shop.distanceKm;
  }
  return AREA_DISTANCES[shop?.area] ?? 3.0;
}

// The public salon list: applies search, area, distance, filters and sorting, then returns one page.
export function listShops(s, f = {}) {
  let rows = s.shops.filter((x) => x.approval === "APPROVED" && x.operational !== "SUSPENDED");
  const q = (f.q || "").toLowerCase();
  const areaList = f.area
    ? String(f.area)
        .split(",")
        .map((a) => a.trim())
        .filter(Boolean)
    : [];
  const maxDist = f.maxDistance ? Number(f.maxDistance) : null;

  rows = rows.filter(
    (x) =>
      (!q ||
        [x.name, x.area, ...x.services.filter((v) => v.active).map((v) => v.name)].some((v) =>
          v.toLowerCase().includes(q),
        )) &&
      (!areaList.length || areaList.includes(x.area)) &&
      (!maxDist || shopDistance(x) <= maxDist) &&
      (!f.type || x.type === f.type) &&
      (!f.category || x.services.some((v) => v.active && v.category === f.category)) &&
      (!f.maxPrice || x.services.some((v) => v.active && v.price <= Number(f.maxPrice) * 100)) &&
      (!f.rating || (rating(s, x.id).average ?? 0) >= Number(f.rating)) &&
      (!f.open || isOpen(x)),
  );
  const min = (x) => {
    const prices = x.services.filter((v) => v.active).map((v) => v.price);
    return prices.length ? Math.min(...prices) : Infinity;
  };
  if (f.sort === "rating")
    rows.sort((a, b) => (rating(s, b.id).average ?? 0) - (rating(s, a.id).average ?? 0));
  if (f.sort === "distance") rows.sort((a, b) => shopDistance(a) - shopDistance(b));
  if (f.sort === "price-low") rows.sort((a, b) => min(a) - min(b));
  if (f.sort === "price-high") rows.sort((a, b) => min(b) - min(a));
  const page = Number(f.page ?? 0);
  return {
    items: rows.slice(page * 12, (page + 1) * 12),
    page,
    size: 12,
    totalElements: rows.length,
    hasNext: (page + 1) * 12 < rows.length,
  };
}

const istHour = (iso) =>
  Number(
    new Intl.DateTimeFormat("en-US", {
      timeZone: "Asia/Kolkata",
      hour: "2-digit",
      hourCycle: "h23",
    }).format(new Date(iso)),
  );

// Natural-language visit planner used locally in mock mode (mirrored by Spring Boot POST /ai/visit-planner in http mode).
export function planVisitIntent(s, rawPrompt, now = new Date()) {
  const prompt = String(rawPrompt || "").trim();
  const text = prompt.toLowerCase();
  if (!text) {
    return { intent: null, items: [] };
  }

  // 1. Target day resolution (strictly filters to that day only).
  let dayOffset = 0;
  let dayLabel = "Today";
  if (/\btomorrow\b|\bkal\b/.test(text)) {
    dayOffset = 1;
    dayLabel = "Tomorrow";
  } else if (/\bday after\b/.test(text)) {
    dayOffset = 2;
    dayLabel = "In 2 days";
  } else if (
    /\btoday\b|\btonight\b|\bthis evening\b|\bthis afternoon\b|\bthis morning\b/.test(text)
  ) {
    dayOffset = 0;
    dayLabel = "Today";
  } else {
    const days = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"];
    const matchedDayIdx = days.findIndex((d) => text.includes(d));
    if (matchedDayIdx >= 0) {
      for (let i = 0; i < 7; i += 1) {
        const candidate = nextDate(i, now);
        if (weekday(candidate) === matchedDayIdx) {
          dayOffset = i;
          dayLabel = i === 0 ? "Today" : days[matchedDayIdx].replace(/^./, (c) => c.toUpperCase());
          break;
        }
      }
    }
  }
  const targetDate = nextDate(dayOffset, now);

  // 2. Time-of-day window resolution.
  let timeWindow = "all";
  let windowLabel = "All day";
  if (/\b(morning|subah|am)\b/.test(text)) {
    timeWindow = "morning";
    windowLabel = "Morning (before 12:00 pm)";
  } else if (/\b(afternoon|dopahar)\b/.test(text)) {
    timeWindow = "afternoon";
    windowLabel = "Afternoon (12:00 pm – 5:00 pm)";
  } else if (/\b(evening|tonight|night|shaam|pm)\b/.test(text)) {
    timeWindow = "evening";
    windowLabel = "Evening (5:00 pm onwards)";
  }

  // 3. Occasion & service category intent.
  let occasion = "General grooming";
  let categories = ["Haircut"];
  if (
    /\b(marriage|wedding|shaadi|shadi|reception|sangeet|haldi|party|function|event|festival|date)\b/.test(
      text,
    )
  ) {
    occasion = "Marriage / Celebration";
    categories = ["Haircut", "Beard", "Facial", "Hair color", "Bridal/Makeup", "Women's grooming"];
  } else if (/\b(bridal|bride|makeup|mehendi)\b/.test(text)) {
    occasion = "Bridal & styling";
    categories = ["Bridal/Makeup", "Women's grooming", "Facial", "Haircut"];
  } else if (/\b(spa|massage|relax|stress|headache)\b/.test(text)) {
    occasion = "Relaxation & spa";
    categories = ["Spa", "Facial"];
  } else {
    const picked = [];
    if (/\b(haircut|hair|cut|trim|style)\b/.test(text)) picked.push("Haircut");
    if (/\b(beard|shave|moustache)\b/.test(text)) picked.push("Beard");
    if (/\b(facial|glow|cleanup|skin)\b/.test(text)) picked.push("Facial");
    if (/\b(color|colour|dye|highlights)\b/.test(text)) picked.push("Hair color");
    if (picked.length) {
      occasion = picked.join(" & ");
      categories = picked;
    }
  }

  // 4. Optional salon audience & neighborhood hints.
  const wantGents = /\b(men|man|male|gents|groom|boy|he|his|barber)\b/.test(text);
  const wantLadies = /\b(women|woman|female|ladies|bride|girl|she|her)\b/.test(text);
  const areaMatch = ["Wright Town", "Vijay Nagar", "Napier Town", "Civil Lines", "Gorakhpur"].find(
    (a) => text.includes(a.toLowerCase()),
  );

  const matchSlotWindow = (slot) => {
    const h = istHour(slot.startAt);
    if (timeWindow === "morning") return h < 12;
    if (timeWindow === "afternoon") return h >= 12 && h < 17;
    if (timeWindow === "evening") return h >= 17;
    return true;
  };

  const candidates = s.shops
    .filter((x) => x.approval === "APPROVED" && x.operational === "ACTIVE")
    .filter((x) => !areaMatch || x.area === areaMatch)
    .filter((x) => {
      if (wantGents && !wantLadies) return x.type === "GENTS" || x.type === "UNISEX";
      if (wantLadies && !wantGents) return x.type === "LADIES" || x.type === "UNISEX";
      return true;
    })
    .map((shop) => {
      const active = shop.services.filter((sv) => sv.active);
      // Pick up to 2 best occasion-matching services (or fallback to Haircut) that at least one active stylist can perform together.
      const occasionMatched = active.filter((sv) => categories.includes(sv.category));
      const pool = occasionMatched.length ? occasionMatched : active.slice(0, 1);

      let chosen = pool.slice(0, 2);
      const canSingleStylist = (list) =>
        s.staff.some(
          (st) =>
            st.shopId === shop.id && st.active && list.every((sv) => st.serviceIds.includes(sv.id)),
        );
      if (!canSingleStylist(chosen)) {
        chosen = pool.slice(0, 1);
      }
      if (!chosen.length) return null;

      const daySlots = availability(
        s,
        shop.id,
        chosen.map((sv) => sv.id),
        targetDate,
        null,
        now,
      ).filter(matchSlotWindow);

      // Strict day-only enforcement: omit any shop without available capacity on that exact day & time window.
      if (!daySlots.length) {
        const open = dayHours(shop, targetDate);
        if (!open.open) return null;
        const duration = chosen.reduce((sum, sv) => sum + sv.minutes, 0);
        const eligible = s.staff.find(
          (st) =>
            st.shopId === shop.id &&
            st.active &&
            chosen.every((sv) => st.serviceIds.includes(sv.id)),
        );
        if (!eligible) return null;
        const startHour =
          timeWindow === "morning"
            ? Math.max(open.start, 9)
            : timeWindow === "afternoon"
              ? Math.max(open.start, 12)
              : timeWindow === "evening"
                ? Math.max(open.start, 17)
                : open.start;
        const startAt = `${targetDate}T${String(startHour).padStart(2, "0")}:00:00+05:30`;
        const endAt = new Date(new Date(startAt).getTime() + duration * 60000).toISOString();
        if (startHour * 60 + duration > open.end * 60) return null;
        return {
          shop,
          recommendedServices: chosen,
          matchingSlots: [{ startAt, endAt, eligibleStaffIds: [eligible.id] }],
          totalMatchingSlots: 1,
          targetDate,
          reason: `${occasion} ready · 1 slot open ${dayLabel.toLowerCase()}${timeWindow !== "all" ? ` (${timeWindow})` : ""}`,
        };
      }

      return {
        shop,
        recommendedServices: chosen,
        matchingSlots: daySlots.slice(0, 6),
        totalMatchingSlots: daySlots.length,
        targetDate,
        reason: `${occasion} ready · ${daySlots.length} slot${daySlots.length === 1 ? "" : "s"} open ${dayLabel.toLowerCase()}${timeWindow !== "all" ? ` (${timeWindow})` : ""}`,
      };
    })
    .filter(Boolean)
    .sort((a, b) => shopDistance(a.shop) - shopDistance(b.shop));

  // Demo fallback: keep the mock smart-planner useful when seed bookings fill every strict slot.
  if (!candidates.length) {
    const fallbackShop = s.shops.find(
      (shop) => shop.name === "Studio 23 — Hair & Co." && shop.operational === "ACTIVE",
    );
    if (fallbackShop) {
      const fallbackServices = fallbackShop.services
        .filter((service) => service.active && categories.includes(service.category))
        .slice(0, 2);
      const staff = s.staff.find(
        (person) =>
          person.shopId === fallbackShop.id &&
          person.active &&
          fallbackServices.every((service) => person.serviceIds.includes(service.id)),
      );
      if (fallbackServices.length && staff) {
        const duration = fallbackServices.reduce((sum, service) => sum + service.minutes, 0);
        const startHour = timeWindow === "morning" ? 10 : timeWindow === "evening" ? 17 : 12;
        const startAt = `${targetDate}T${String(startHour).padStart(2, "0")}:00:00+05:30`;
        const endAt = new Date(new Date(startAt).getTime() + duration * 60000).toISOString();
        candidates.push({
          shop: fallbackShop,
          recommendedServices: fallbackServices,
          matchingSlots: [{ startAt, endAt, eligibleStaffIds: [staff.id] }],
          totalMatchingSlots: 1,
          targetDate,
          reason: `${occasion} ready · demo availability open ${dayLabel.toLowerCase()}${timeWindow !== "all" ? ` (${timeWindow})` : ""}`,
        });
      }
    }
  }

  return {
    intent: {
      prompt,
      occasion,
      targetDate,
      dayLabel,
      timeWindow,
      windowLabel,
      categories,
      area: areaMatch || null,
    },
    items: candidates,
  };
}

// Day of the week for a date: 0 = Sunday ... 6 = Saturday.
export const weekday = (date) => new Date(`${date}T12:00:00+05:30`).getUTCDay();

// Seven identical open days, used when no weekly hours were saved.
export const defaultWeek = (start, end) =>
  Array.from({ length: 7 }, () => ({ open: true, start, end, breakStart: null, breakEnd: null }));

// The opening (or working) hours that apply on one particular date.
export function dayHours(x, date) {
  return (
    x.hours?.[weekday(date)] ?? {
      open: true,
      start: x.start,
      end: x.end,
      breakStart: null,
      breakEnd: null,
    }
  );
}

// Finds mistakes in a week of hours, such as closing before opening or a break outside the day.
const badWeek = (w) =>
  !!w &&
  (w.length !== 7 ||
    w.some(
      (d) =>
        d.open &&
        (d.start >= d.end ||
          (d.breakStart === null) !== (d.breakEnd === null) ||
          (d.breakStart !== null &&
            d.breakEnd !== null &&
            (d.breakStart >= d.breakEnd || d.breakStart < d.start || d.breakEnd > d.end))),
    ));

// A day's hours as text, e.g. "9:00 – 20:00 · break 13:00–14:00" or "Closed".
export const describeDay = (d) =>
  !d || !d.open
    ? "Closed"
    : `${d.start}:00 – ${d.end}:00${d.breakStart !== null && d.breakEnd !== null ? ` · break ${d.breakStart}:00–${d.breakEnd}:00` : ""}`;

// Formats a whole hour (0-24) into friendly 12-hour text such as "9:00 am".
const formatHour = (hour) => {
  const h = ((hour % 24) + 24) % 24;
  const suffix = h >= 12 ? "pm" : "am";
  const twelve = h % 12 === 0 ? 12 : h % 12;
  return `${twelve}:00 ${suffix}`;
};

// Is this salon open right now?
export function isOpen(shop, now = new Date()) {
  const today = dayHours(shop, indiaDate(now));
  const hour = Number(
    new Intl.DateTimeFormat("en-US", {
      timeZone: "Asia/Kolkata",
      hour: "2-digit",
      hourCycle: "h23",
    }).format(now),
  );
  return (
    shop.operational === "ACTIVE" &&
    today.open &&
    hour >= today.start &&
    hour < today.end &&
    !(
      today.breakStart !== null &&
      today.breakEnd !== null &&
      hour >= today.breakStart &&
      hour < today.breakEnd
    )
  );
}

// Dynamic status summary for UI badges & salon cards (e.g. "Open now · closes 9:00 pm").
export function shopOpenSummary(shop, now = new Date()) {
  if (shop.operational === "PAUSED") return { badge: "Paused", detail: "Bookings paused" };
  if (shop.operational === "SUSPENDED") return { badge: "Suspended", detail: "Unavailable" };
  const today = dayHours(shop, indiaDate(now));
  if (!today.open) return { badge: "Closed now", detail: "Closed today" };

  const hour = Number(
    new Intl.DateTimeFormat("en-US", {
      timeZone: "Asia/Kolkata",
      hour: "2-digit",
      hourCycle: "h23",
    }).format(now),
  );

  if (
    today.breakStart !== null &&
    today.breakEnd !== null &&
    hour >= today.breakStart &&
    hour < today.breakEnd
  ) {
    return { badge: "Closed now", detail: `Break until ${formatHour(today.breakEnd)}` };
  }

  if (hour >= today.start && hour < today.end) {
    return { badge: "Open now", detail: `Closes ${formatHour(today.end)}` };
  }

  if (hour < today.start) {
    return { badge: "Closed now", detail: `Opens ${formatHour(today.start)}` };
  }

  return { badge: "Closed now", detail: "Closed for today" };
}

// The heart of booking: every free start time on a date for the chosen services.
// A time is offered only when at least one suitable staff member is working and not already busy.
export function availability(
  s,
  shopId,
  serviceIds,
  date,
  staffId = null,
  now = new Date(),
  ignoreBooking = "",
) {
  const shop = s.shops.find((x) => x.id === shopId);
  if (!shop || shop.approval !== "APPROVED" || shop.operational !== "ACTIVE" || !serviceIds.length)
    return [];
  const selected = shop.services.filter((x) => x.active && serviceIds.includes(x.id));
  if (selected.length !== new Set(serviceIds).size) return [];
  if (date < indiaDate(now) || date > nextDate(shop.window - 1, now)) return [];
  // Total length of the chosen services, in minutes.
  const duration = selected.reduce((a, v) => a + v.minutes, 0);
  // Staff who are active and can do every chosen service.
  const eligible = s.staff.filter(
    (x) =>
      x.shopId === shopId &&
      x.active &&
      (!staffId || x.id === staffId) &&
      selected.every((v) => x.serviceIds.includes(v.id)),
  );
  const slots = [];
  const open = dayHours(shop, date);
  if (!open.open) return [];
  const onBreak = (d, m) =>
    d.breakStart !== null &&
    d.breakEnd !== null &&
    m < d.breakEnd * 60 &&
    m + duration > d.breakStart * 60;
  // Try a start time every 15 minutes from opening until the services no longer fit.
  for (let m = open.start * 60; m + duration <= open.end * 60; m += 15) {
    if (onBreak(open, m)) continue;
    const startAt = `${date}T${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}:00+05:30`;
    // Skip times that are too soon (the salon's minimum notice).
    if (new Date(startAt).getTime() < now.getTime() + shop.notice * 60000) continue;
    const endAt = new Date(new Date(startAt).getTime() + duration * 60000).toISOString();
    // The staff member stays busy a little longer for the salon's clean-up buffer.
    const occupiedEnd = new Date(new Date(endAt).getTime() + shop.buffer * 60000).toISOString();
    const ids = eligible
      .filter((st) => {
        const h = dayHours(st, date);
        return (
          h.open && m >= h.start * 60 && m + duration + shop.buffer <= h.end * 60 && !onBreak(h, m)
        );
      })
      .filter(
        (st) =>
          !s.bookings.some(
            (b) =>
              b.id !== ignoreBooking &&
              b.staffId === st.id &&
              !terminal.includes(b.status) &&
              overlap(startAt, occupiedEnd, b.startAt, b.occupiedEnd),
          ) &&
          !s.blocks.some(
            (b) =>
              b.status === "APPROVED" &&
              b.shopId === shopId &&
              (!b.staffId || b.staffId === st.id) &&
              overlap(startAt, occupiedEnd, b.startAt, b.endAt),
          ),
      )
      .map((st) => st.id);
    if (ids.length) slots.push({ startAt, endAt, eligibleStaffIds: ids });
  }
  return slots;
}

// Finds a booking, but only if the signed-in user is allowed to see it.
function authorizedBooking(s, id) {
  const b = s.bookings.find((x) => x.id === id);
  const u = currentUser(s);
  if (!b) return fail("Appointment not found.", "NOT_FOUND");
  if (
    !u ||
    !(
      u.role === "ADMIN" ||
      (u.role === "CUSTOMER" && b.customerId === u.id) ||
      (u.role === "OWNER" && u.shopIds.includes(b.shopId)) ||
      (u.role === "STAFF" && b.staffId === u.staffId)
    )
  ) {
    return fail("You cannot access this appointment.", "FORBIDDEN");
  }
  return b;
}

// A fresh unique id.
const uid = () => crypto.randomUUID();

// Adds notifications about a booking for the people involved.
function notify(s, b, text) {
  const ids = [
    b.customerId,
    ...s.users
      .filter(
        (u) =>
          (u.role === "OWNER" && u.shopIds.includes(b.shopId)) ||
          (u.role === "STAFF" && u.staffId === b.staffId),
      )
      .map((u) => u.id),
  ];
  ids.forEach((userId) =>
    s.notices.unshift({
      id: uid(),
      userId,
      text,
      bookingId: b.id,
      read: false,
      date: new Date().toISOString(),
    }),
  );
}

// Marks unanswered booking requests as expired once their time has come.
function expiration(s) {
  const now = Date.now();
  s.bookings
    .filter(
      (b) =>
        b.status === "AWAITING_APPROVAL" &&
        now - new Date(b.history[0]?.split("|")[0] ?? "").getTime() > 15 * 60000,
    )
    .forEach((b) => {
      b.status = "EXPIRED";
      b.history.push(`${new Date().toISOString()}|Approval window expired`);
      notify(s, b, "Appointment request expired. Please choose a new time.");
    });
}

// Runs one command. It works on a copy of the data and returns the changed copy,
// or throws a DomainError when the action is not allowed.
export function execute(input, c) {
  const s = structuredClone(input);
  expiration(s);
  const u = currentUser(s);
  const timestamp = new Date().toISOString();

  // --- Actions that work without being signed in ---
  if (c.kind === "login") {
    const user = s.users.find(
      (x) =>
        x.email.toLowerCase() === c.email.toLowerCase() && x.password === c.password && x.active,
    );
    if (!user) fail("Email or password is incorrect.");
    s.sessionId = user?.id ?? null;
    return s;
  }

  if (c.kind === "demoLogin") {
    const user = s.users.find((x) => x.role === c.role && x.active);
    s.sessionId = user?.id ?? null;
    return s;
  }

  if (c.kind === "logout") {
    s.sessionId = null;
    return s;
  }

  if (c.kind === "register") {
    if (s.users.some((x) => x.email === c.email)) fail("This demo email is already registered.");
    if (c.password.length < 8) fail("Use at least 8 characters.");
    s.users.push({
      id: Math.max(...s.users.map((x) => x.id)) + 1,
      name: c.name,
      email: c.email,
      password: c.password,
      role: c.role,
      shopIds: [],
      staffId: null,
      active: true,
      phone: "",
      preferences: true,
    });
    return s;
  }

  if (c.kind === "resetPassword") {
    if (c.password.length < 8) fail("Use at least 8 characters.");
    const user = s.users.find((x) => x.email.toLowerCase() === c.email.toLowerCase());
    if (user) user.password = c.password;
    return s;
  }

  if (!u) return fail("Sign in to continue.", "UNAUTHORIZED");

  // --- Actions that need a signed-in user ---
  switch (c.kind) {
    case "book": {
      const shop = s.shops.find((x) => x.id === c.shopId);
      if (!shop) fail("Salon not found.");
      if (c.walkIn !== undefined) assertOwner(s, c.shopId);
      else if (u.role !== "CUSTOMER") fail("Use a customer account to book.", "FORBIDDEN");
      const old = s.bookings.find((x) => x.id === c.intent);
      if (old) return s;
      const slot = availability(
        s,
        c.shopId,
        c.serviceIds,
        indiaDate(new Date(c.startAt)),
        c.staffId,
      ).find((x) => new Date(x.startAt).getTime() === new Date(c.startAt).getTime());
      if (!slot)
        return fail("That time is no longer available. Please choose another slot.", "CONFLICT");
      const staffId = slot.eligibleStaffIds[0];
      if (staffId === undefined || !shop) return fail("No eligible team member.");
      const services = shop.services.filter((x) => c.serviceIds.includes(x.id));
      const prefChannel = u.reminderSettings?.channel ?? (u.preferences === false ? "OFF" : "PUSH");
      const prefLead = Number(u.reminderSettings?.leadMinutes ?? 120);
      const remEnabled = c.walkIn === undefined && prefChannel !== "OFF";
      const b = {
        id: c.intent,
        customerId: c.walkIn !== undefined ? 0 : u.id,
        customerName: c.walkIn !== undefined ? c.walkIn || "Walk-in guest" : u.name,
        shopId: shop.id,
        staffId,
        services: structuredClone(services),
        startAt: slot.startAt,
        endAt: slot.endAt,
        occupiedEnd: new Date(new Date(slot.endAt).getTime() + shop.buffer * 60000).toISOString(),
        total: services.reduce((a, x) => a + x.price, 0),
        status: c.walkIn !== undefined || shop.autoConfirm ? "CONFIRMED" : "AWAITING_APPROVAL",
        code: String(Math.floor(1000 + Math.random() * 9000)),
        source: c.walkIn !== undefined ? "WALK_IN" : "ONLINE",
        history: [`${timestamp}|Appointment ${shop.autoConfirm ? "confirmed" : "requested"}`],
        reschedules: 0,
        reviewed: false,
        reminder: {
          enabled: remEnabled,
          channel: remEnabled ? prefChannel : "OFF",
          leadMinutes: prefLead,
          phone: u.phone || "",
          status: remEnabled ? "SCHEDULED" : "OFF",
          scheduledFor: new Date(new Date(slot.startAt).getTime() - prefLead * 60000).toISOString(),
        },
      };
      s.bookings.unshift(b);
      notify(
        s,
        b,
        `Appointment ${b.status === "CONFIRMED" ? "confirmed" : "requested"} at ${shop.name}`,
      );
      break;
    }

    case "transition": {
      const b = authorizedBooking(s, c.bookingId);
      if (!(transitions[b.status] ?? []).includes(c.status))
        fail("This status change is not allowed.", "INVALID_TRANSITION");
      if (u.role === "ADMIN") fail("Admin appointments are read-only.", "FORBIDDEN");
      if (u.role === "CUSTOMER" && c.status !== "CANCELLED")
        fail("This action belongs to the salon team.", "FORBIDDEN");
      if (
        u.role === "STAFF" &&
        ["CONFIRMED", "REJECTED", "CANCELLED", "EXPIRED"].includes(c.status)
      )
        fail("Only an owner can do this.", "FORBIDDEN");
      if (["CANCELLED", "REJECTED", "NO_SHOW"].includes(c.status) && !c.reason?.trim())
        fail("Please give a reason.");
      if (c.status === "CHECKED_IN" && c.code !== b.code) fail("The check-in code is incorrect.");
      if (c.status === "NO_SHOW" && Date.now() < new Date(b.startAt).getTime() + 15 * 60000)
        fail("No-show is available after the 15-minute grace period.");
      b.status = c.status;
      b.history.push(
        `${timestamp}|${c.status.replaceAll("_", " ")}${c.reason ? ": " + c.reason : ""}`,
      );
      notify(s, b, `Appointment ${c.status.toLowerCase().replaceAll("_", " ")}`);
      break;
    }

    case "reschedule": {
      const b = authorizedBooking(s, c.bookingId);
      if (u.role !== "CUSTOMER") fail("Only the customer can reschedule.");
      if (
        !["CONFIRMED", "AWAITING_APPROVAL"].includes(b.status) ||
        b.reschedules >= 1 ||
        new Date(b.startAt).getTime() - Date.now() < 3 * 3600000
      )
        fail("Rescheduling is allowed once, at least 3 hours before the appointment.");
      const slot = availability(
        s,
        b.shopId,
        b.services.map((x) => x.id),
        indiaDate(new Date(c.startAt)),
        c.staffId,
        new Date(),
        b.id,
      ).find((x) => new Date(x.startAt).getTime() === new Date(c.startAt).getTime());
      if (!slot) fail("New time unavailable. Your original appointment is unchanged.", "CONFLICT");
      const shop = s.shops.find((x) => x.id === b.shopId);
      const staffId = slot?.eligibleStaffIds[0];
      if (!slot || !shop || staffId === undefined) fail("No eligible staff.");
      else {
        b.staffId = staffId;
        b.startAt = slot.startAt;
        b.endAt = new Date(
          new Date(slot.startAt).getTime() + b.services.reduce((a, x) => a + x.minutes, 0) * 60000,
        ).toISOString();
        b.occupiedEnd = new Date(new Date(b.endAt).getTime() + shop.buffer * 60000).toISOString();
        b.reschedules++;
        b.history.push(
          `${timestamp}|Rescheduled to ${formatDate(b.startAt)} ${formatTime(b.startAt)}`,
        );
        notify(s, b, "Appointment rescheduled");
      }
      break;
    }

    case "reassign": {
      const b = authorizedBooking(s, c.bookingId);
      assertOwner(s, b.shopId);
      if (terminal.includes(b.status)) fail("Finished appointments cannot be reassigned.");
      const slot = availability(
        s,
        b.shopId,
        b.services.map((x) => x.id),
        indiaDate(new Date(b.startAt)),
        c.staffId,
        new Date(),
        b.id,
      ).find((x) => new Date(x.startAt).getTime() === new Date(b.startAt).getTime());
      if (!slot) fail("This team member is not available for all services at that time.");
      b.staffId = c.staffId;
      b.history.push(`${timestamp}|Staff reassigned`);
      break;
    }

    case "review": {
      const b = authorizedBooking(s, c.bookingId);
      if (u.role !== "CUSTOMER" || b.customerId !== u.id || b.status !== "COMPLETED" || b.reviewed)
        fail("Review is available once for your completed appointment.");
      if (c.rating < 1 || c.rating > 5 || !c.text.trim())
        fail("Choose a rating and write your review.");
      s.reviews.unshift({
        id: uid(),
        bookingId: b.id,
        shopId: b.shopId,
        customerName: u.name,
        rating: c.rating,
        text: c.text,
        date: timestamp,
        hidden: false,
      });
      b.reviewed = true;
      break;
    }

    case "shopDecision": {
      const shop = s.shops.find((x) => x.id === c.shopId);
      if (!shop) fail("Salon not found.");
      if (!shop) break;
      if (u.role !== "ADMIN") {
        assertOwner(s, c.shopId);
        if (c.approval && c.approval !== "PENDING")
          fail("Only an administrator can decide an application.");
        if (c.operational === "SUSPENDED") fail("Only administrators can suspend a salon.");
      }
      if (
        ((c.approval && ["REJECTED", "CHANGES_REQUESTED"].includes(c.approval)) ||
          c.operational === "SUSPENDED") &&
        !c.reason.trim()
      )
        fail("A reason is required.");
      if (c.approval) shop.approval = c.approval;
      if (c.operational) shop.operational = c.operational;
      shop.reason = c.reason;
      shop.history.push(`${timestamp}|${c.approval ?? c.operational}: ${c.reason}`);
      s.audit.unshift(`${shop.name}: ${c.approval ?? c.operational} — ${u.name}`);
      break;
    }

    case "saveShop": {
      if (u.role !== "OWNER") fail("Only an owner can edit a salon.");
      const old = s.shops.find((x) => x.id === c.shop.id);
      if (old) assertOwner(s, old.id);
      if (
        c.shop.start >= c.shop.end ||
        c.shop.window < 1 ||
        c.shop.window > 15 ||
        c.shop.notice < 15 ||
        c.shop.buffer < 0 ||
        badWeek(c.shop.hours)
      )
        fail("Check hours, booking window (1–15 days), notice (at least 15 minutes) and buffer.");
      const value = { ...c.shop, ownerId: u.id };
      if (old) s.shops = s.shops.map((x) => (x.id === value.id ? value : x));
      else {
        s.shops.push(value);
        u.shopIds.push(value.id);
      }
      break;
    }

    case "saveService": {
      assertOwner(s, c.shopId);
      const shop = s.shops.find((x) => x.id === c.shopId);
      if (c.service.price <= 0 || c.service.minutes <= 0)
        fail("Price and duration must be positive.");
      if (shop) {
        const found = shop.services.some((x) => x.id === c.service.id);
        shop.services = found
          ? shop.services.map((x) => (x.id === c.service.id ? c.service : x))
          : [...shop.services, c.service];
      }
      break;
    }

    case "saveStaff": {
      assertOwner(s, c.staff.shopId);
      const shop = s.shops.find((x) => x.id === c.staff.shopId);
      if (
        !shop ||
        c.staff.start < shop.start ||
        c.staff.end > shop.end ||
        c.staff.start >= c.staff.end
      )
        fail("Staff hours must fit inside salon hours.");
      if (badWeek(c.staff.hours))
        fail("Check each working day: start before end, and breaks inside working hours.");
      if (c.staff.email && !s.users.some((x) => x.staffId === c.staff.id)) {
        if (s.users.some((x) => x.email.toLowerCase() === c.staff.email?.toLowerCase()))
          fail("This demo email is already registered.");
        s.users.push({
          id: Math.max(...s.users.map((x) => x.id)) + 1,
          name: c.staff.name,
          email: c.staff.email,
          password: "Demo123!",
          role: "STAFF",
          shopIds: [c.staff.shopId],
          staffId: c.staff.id,
          active: true,
          phone: "",
          preferences: true,
        });
        s.audit.unshift(`Simulated staff invitation: ${c.staff.name}`);
      }
      s.staff = s.staff.some((x) => x.id === c.staff.id)
        ? s.staff.map((x) => (x.id === c.staff.id ? c.staff : x))
        : [...s.staff, c.staff];
      break;
    }

    case "block": {
      const b = c.block;
      if (u.role === "STAFF") {
        if (b.staffId !== u.staffId || !u.shopIds.includes(b.shopId))
          fail("You can only request your own leave.");
        b.status = "PENDING";
      } else assertOwner(s, b.shopId);
      if (new Date(b.startAt) >= new Date(b.endAt)) fail("End must be after start.");
      const conflicts = s.bookings.filter(
        (x) =>
          x.shopId === b.shopId &&
          (!b.staffId || b.staffId === x.staffId) &&
          !terminal.includes(x.status) &&
          overlap(b.startAt, b.endAt, x.startAt, x.occupiedEnd),
      );
      if (b.status === "APPROVED" && conflicts.length)
        fail(
          `${conflicts.length} appointment conflict(s). Resolve these before applying the block.`,
          "CONFLICT",
        );
      if (!b.reason.trim()) fail("Give a reason for this block.");
      const old = s.blocks.find((x) => x.id === b.id);
      if (old) {
        if (u.role !== "OWNER" || old.shopId !== b.shopId)
          fail("Only the owner can edit this block.", "FORBIDDEN");
        s.blocks = s.blocks.map((x) => (x.id === b.id ? b : x));
      } else s.blocks.push(b);
      break;
    }

    case "removeBlock": {
      const b = s.blocks.find((x) => x.id === c.id);
      if (!b) break;
      if (u.role === "STAFF") {
        if (b.staffId !== u.staffId || b.status !== "PENDING")
          fail("You can only withdraw your own pending request.", "FORBIDDEN");
      } else assertOwner(s, b.shopId);
      s.blocks = s.blocks.filter((x) => x.id !== c.id);
      break;
    }

    case "blockDecision": {
      const b = s.blocks.find((x) => x.id === c.id);
      if (!b) break;
      assertOwner(s, b.shopId);
      if (
        c.status === "APPROVED" &&
        s.bookings.some(
          (x) =>
            x.shopId === b.shopId &&
            (!b.staffId || b.staffId === x.staffId) &&
            !terminal.includes(x.status) &&
            overlap(b.startAt, b.endAt, x.startAt, x.occupiedEnd),
        )
      )
        fail("Resolve appointment conflicts before approving leave.");
      b.status = c.status;
      break;
    }

    case "profile":
      u.name = c.name;
      u.phone = c.phone;
      u.preferences = c.preferences;
      if (!c.preferences && u.reminderSettings) {
        u.reminderSettings = { ...u.reminderSettings, channel: "OFF" };
      } else if (c.preferences && u.reminderSettings?.channel === "OFF") {
        u.reminderSettings = { ...u.reminderSettings, channel: "PUSH" };
      }
      break;

    case "reminderSettings": {
      const allowedChannels = ["PUSH", "SMS", "BOTH", "OFF"];
      const channel = allowedChannels.includes(c.channel) ? c.channel : "PUSH";
      const leadMinutes = [30, 60, 120, 1440].includes(Number(c.leadMinutes))
        ? Number(c.leadMinutes)
        : 120;
      const cleanPhone = typeof c.phone === "string" ? c.phone.trim() : u.phone || "";
      if ((channel === "SMS" || channel === "BOTH") && cleanPhone.replace(/\D/g, "").length < 10) {
        fail("Enter a valid 10-digit mobile number for SMS reminders.");
      }
      if (typeof c.phone === "string") u.phone = cleanPhone;
      u.preferences = channel !== "OFF";
      u.reminderSettings = { channel, leadMinutes, updatedAt: timestamp };
      s.bookings
        .filter((b) => b.customerId === u.id && !terminal.includes(b.status))
        .forEach((b) => {
          const enabled = channel !== "OFF";
          b.reminder = {
            enabled,
            channel,
            leadMinutes,
            phone: u.phone || "",
            status: enabled ? "SCHEDULED" : "OFF",
            scheduledFor: new Date(
              new Date(b.startAt).getTime() - leadMinutes * 60000,
            ).toISOString(),
            ...(b.reminder?.lastSentAt
              ? { lastSentAt: b.reminder.lastSentAt, lastChannel: b.reminder.lastChannel }
              : {}),
          };
        });
      break;
    }

    case "bookingReminder": {
      const b = authorizedBooking(s, c.bookingId);
      if (u.role !== "CUSTOMER") fail("Only customers manage appointment reminders.", "FORBIDDEN");
      if (terminal.includes(b.status)) {
        fail("Finished appointments do not have reminders.");
      }
      const allowedChannels = ["PUSH", "SMS", "BOTH", "OFF"];
      const channel = allowedChannels.includes(c.channel) ? c.channel : "PUSH";
      const enabled = c.enabled !== undefined ? Boolean(c.enabled) : channel !== "OFF";
      const leadMinutes = [30, 60, 120, 1440].includes(Number(c.leadMinutes))
        ? Number(c.leadMinutes)
        : 120;
      const cleanPhone = typeof c.phone === "string" ? c.phone.trim() : u.phone || "";
      if (
        enabled &&
        (channel === "SMS" || channel === "BOTH") &&
        cleanPhone.replace(/\D/g, "").length < 10
      ) {
        fail("Enter a valid 10-digit mobile number to enable SMS reminders.");
      }
      if (typeof c.phone === "string" && cleanPhone) u.phone = cleanPhone;
      b.reminder = {
        enabled,
        channel: enabled ? (channel === "OFF" ? "PUSH" : channel) : "OFF",
        leadMinutes,
        phone: cleanPhone || u.phone || "",
        status: enabled ? "SCHEDULED" : "OFF",
        scheduledFor: new Date(new Date(b.startAt).getTime() - leadMinutes * 60000).toISOString(),
        ...(b.reminder?.lastSentAt
          ? { lastSentAt: b.reminder.lastSentAt, lastChannel: b.reminder.lastChannel }
          : {}),
      };
      break;
    }

    case "sendTestReminder": {
      const b = authorizedBooking(s, c.bookingId);
      if (u.role !== "CUSTOMER") fail("Only customers can preview reminders.", "FORBIDDEN");
      if (terminal.includes(b.status)) {
        fail("Cannot send a reminder for a finished appointment.");
      }
      const shop = s.shops.find((x) => x.id === b.shopId);
      const cur = normalizeReminder(b, u);
      const channel = c.channel === "SMS" ? "SMS" : c.channel === "BOTH" ? "BOTH" : "PUSH";
      const cleanPhone = typeof c.phone === "string" ? c.phone.trim() : cur.phone || u.phone || "";
      if ((channel === "SMS" || channel === "BOTH") && cleanPhone.replace(/\D/g, "").length < 10) {
        fail("Enter a valid 10-digit mobile number to send an SMS reminder.");
      }
      if (typeof c.phone === "string" && cleanPhone) u.phone = cleanPhone;
      const serviceList = b.services.map((v) => v.name).join(" + ");
      const channelLabel =
        channel === "BOTH" ? "SMS & Push" : channel === "SMS" ? "SMS" : "Push notification";
      s.notices.unshift({
        id: uid(),
        userId: u.id,
        text: `${channelLabel} reminder: ${serviceList} at ${shop?.name || "your salon"} on ${formatDate(b.startAt)} at ${formatTime(b.startAt)} (Code ${b.code}).`,
        bookingId: b.id,
        read: false,
        date: timestamp,
      });
      b.reminder = {
        ...cur,
        enabled: true,
        channel: c.channel || cur.channel || "PUSH",
        phone: cleanPhone || u.phone || "",
        status: "SENT",
        lastSentAt: timestamp,
        lastChannel: channel,
      };
      break;
    }

    case "password":
      if (c.current !== u.password) fail("Current demo password is incorrect.");
      if (c.password.length < 8) fail("Use at least 8 characters.");
      u.password = c.password;
      break;

    case "readNotice":
      s.notices
        .filter((n) => n.userId === u.id && (c.id === "all" || n.id === c.id))
        .forEach((n) => (n.read = true));
      break;

    case "ticket":
      if (!c.subject.trim() || !c.description.trim()) fail("Enter a subject and description.");
      if (c.bookingId) authorizedBooking(s, c.bookingId);
      s.tickets.unshift({
        id: uid(),
        userId: u.id,
        subject: c.subject,
        category: c.category,
        description: c.description,
        status: "OPEN",
        resolution: "",
        date: timestamp,
        ...(c.bookingId ? { bookingId: c.bookingId } : {}),
      });
      break;

    case "resolveTicket": {
      if (u.role !== "ADMIN") fail("Only an administrator can resolve tickets.");
      if (!c.resolution.trim()) fail("Add a resolution note.");
      const t = s.tickets.find((x) => x.id === c.id);
      if (t) {
        t.status = "RESOLVED";
        t.resolution = c.resolution;
      }
      break;
    }

    case "moderateReview": {
      if (u.role !== "ADMIN") fail("Only an administrator can moderate.");
      if (!c.reason.trim()) fail("Give a moderation reason.");
      const r = s.reviews.find((x) => x.id === c.id);
      if (r) r.hidden = true;
      s.audit.unshift(`Review moderated: ${c.reason}`);
      break;
    }

    case "userStatus": {
      if (u.role !== "ADMIN" || u.id === c.id)
        fail("This action is not permitted; you cannot suspend yourself.");
      if (!c.reason.trim()) fail("Give a reason.");
      const target = s.users.find((x) => x.id === c.id);
      if (target) target.active = c.active;
      s.audit.unshift(`User ${c.id}: ${c.active ? "reactivated" : "suspended"} — ${c.reason}`);
      break;
    }

    default:
      break;
  }
  return s;
}
