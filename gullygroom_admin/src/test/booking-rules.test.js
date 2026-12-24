// Automatic checks for the booking rules. Each 'it(...)' block proves one rule still works.

import { describe, expect, it } from "vitest";
import { seed } from "@/mocks/seed";
import {
  availability,
  execute,
  overlap,
  listShops,
  planVisitIntent,
  shopDistance,
  currentUser,
  defaultWeek,
  weekday,
} from "@/mocks/engine";
import { nextDate, indiaDate } from "@/config/brand";

const login = (s, role) => execute(s, { kind: "demoLogin", role });

function booked() {
  let s = login(seed(), "CUSTOMER");
  const slot = availability(s, 1, [101, 102], nextDate(1), 11)[0];
  if (!slot) throw new Error("Expected seeded availability");
  s = execute(s, {
    kind: "book",
    shopId: 1,
    serviceIds: [101, 102],
    staffId: 11,
    startAt: slot.startAt,
    intent: "test-booking",
  });
  return s;
}

const booking = (s) => {
  const b = s.bookings[0];
  if (!b) throw new Error("Expected booking");
  return b;
};

describe("Phase 1 demo booking rules", () => {
  it("uses half-open intervals: touching intervals do not overlap", () => {
    expect(
      overlap("2026-12-07T10:00Z", "2026-12-07T10:30Z", "2026-12-07T10:30Z", "2026-12-07T11:00Z"),
    ).toBe(false);
    expect(
      overlap("2026-12-07T10:00Z", "2026-12-07T10:35Z", "2026-12-07T10:30Z", "2026-12-07T11:00Z"),
    ).toBe(true);
  });

  it("combines two services for one eligible staff member with a ₹400 snapshot and 45-minute duration", () => {
    const b = booking(booked());
    expect(b.total).toBe(40000);
    expect(b.services.map((x) => x.id)).toEqual([101, 102]);
    expect(new Date(b.endAt).getTime() - new Date(b.startAt).getTime()).toBe(45 * 60000);
    expect(b.staffId).toBe(11);
  });

  it("reserves pending capacity and includes the 5-minute buffer", () => {
    const s = booked();
    const b = booking(s);
    expect(b.status).toBe("AWAITING_APPROVAL");
    expect(new Date(b.occupiedEnd).getTime() - new Date(b.endAt).getTime()).toBe(5 * 60000);
    expect(() =>
      execute(s, {
        kind: "book",
        shopId: 1,
        serviceIds: [101],
        staffId: 11,
        startAt: b.startAt,
        intent: "overlap",
      }),
    ).toThrow("no longer available");
  });

  it("keeps booking snapshots after service price edits", () => {
    let s = booked();
    const service = s.shops[0]?.services[0];
    if (!service) throw new Error("Missing fixture");
    s = login(s, "OWNER");
    s = execute(s, { kind: "saveService", shopId: 1, service: { ...service, price: 99900 } });
    expect(booking(s).total).toBe(40000);
    expect(booking(s).services[0]?.price).toBe(25000);
  });

  it("cancellation frees the same staff capacity without a refund", () => {
    let s = booked();
    const b = booking(s);
    s = execute(s, {
      kind: "transition",
      bookingId: b.id,
      status: "CANCELLED",
      reason: "Plans changed",
    });
    expect(
      availability(s, 1, [101, 102], nextDate(1), 11).some((x) => x.startAt === b.startAt),
    ).toBe(true);
  });

  it("walk-ins use the same capacity as online bookings", () => {
    let s = login(seed(), "OWNER");
    const slot = availability(s, 1, [101], nextDate(1), 11)[0];
    if (!slot) throw new Error("No slots");
    s = execute(s, {
      kind: "book",
      shopId: 1,
      serviceIds: [101],
      staffId: 11,
      startAt: slot.startAt,
      intent: "walk-in",
      walkIn: "Demo guest",
    });
    s = login(s, "CUSTOMER");
    expect(() =>
      execute(s, {
        kind: "book",
        shopId: 1,
        serviceIds: [101],
        staffId: 11,
        startAt: slot.startAt,
        intent: "online",
      }),
    ).toThrow("no longer available");
  });

  it("requires valid transitions and an exact check-in code", () => {
    let s = booked();
    s = login(s, "OWNER");
    expect(() =>
      execute(s, { kind: "transition", bookingId: "test-booking", status: "COMPLETED" }),
    ).toThrow("not allowed");
    s = execute(s, { kind: "transition", bookingId: "test-booking", status: "CONFIRMED" });
    s = login(s, "STAFF");
    expect(() =>
      execute(s, {
        kind: "transition",
        bookingId: "test-booking",
        status: "CHECKED_IN",
        code: "0000",
      }),
    ).toThrow("incorrect");
  });

  it("permits one review only after completion of the customer’s own booking", () => {
    let s = booked();
    expect(() =>
      execute(s, { kind: "review", bookingId: "test-booking", rating: 5, text: "Good visit" }),
    ).toThrow("completed");
    s = login(s, "OWNER");
    s = execute(s, { kind: "transition", bookingId: "test-booking", status: "CONFIRMED" });
    s = login(s, "STAFF");
    s = execute(s, {
      kind: "transition",
      bookingId: "test-booking",
      status: "CHECKED_IN",
      code: booking(s).code,
    });
    s = execute(s, { kind: "transition", bookingId: "test-booking", status: "IN_SERVICE" });
    s = execute(s, { kind: "transition", bookingId: "test-booking", status: "COMPLETED" });
    s = login(s, "CUSTOMER");
    s = execute(s, { kind: "review", bookingId: "test-booking", rating: 5, text: "Good visit" });
    expect(s.reviews.filter((x) => x.bookingId === "test-booking")).toHaveLength(1);
    expect(() =>
      execute(s, { kind: "review", bookingId: "test-booking", rating: 4, text: "Again" }),
    ).toThrow("once");
  });

  it("prevents owners accessing another owner’s resources", () => {
    const s = login(seed(), "OWNER");
    const st = s.staff.find((x) => x.shopId === 2);
    if (!st) throw new Error("Missing staff");
    expect(() => execute(s, { kind: "saveStaff", staff: st })).toThrow("not in your workspace");
  });

  it("staff cannot operate another stylist’s appointment", () => {
    let s = login(seed(), "CUSTOMER");
    const slot = availability(s, 1, [101], nextDate(1), 12)[0];
    if (!slot) throw new Error("No slot");
    s = execute(s, {
      kind: "book",
      shopId: 1,
      serviceIds: [101],
      staffId: 12,
      startAt: slot.startAt,
      intent: "other-staff",
    });
    s = login(s, "OWNER");
    s = execute(s, { kind: "transition", bookingId: "other-staff", status: "CONFIRMED" });
    s = login(s, "STAFF");
    expect(() =>
      execute(s, {
        kind: "transition",
        bookingId: "other-staff",
        status: "CHECKED_IN",
        code: booking(s).code,
      }),
    ).toThrow("cannot access");
  });

  it("suspended salons are neither discoverable nor bookable", () => {
    let s = login(seed(), "ADMIN");
    s = execute(s, {
      kind: "shopDecision",
      shopId: 1,
      operational: "SUSPENDED",
      reason: "Demo quality review",
    });
    expect(listShops(s).items.some((x) => x.id === 1)).toBe(false);
    expect(availability(s, 1, [101], nextDate(1))).toEqual([]);
  });

  it("admin changes requested then approval updates discovery", () => {
    let s = login(seed(), "ADMIN");
    s = execute(s, {
      kind: "shopDecision",
      shopId: 5,
      approval: "CHANGES_REQUESTED",
      reason: "Clarify hours",
    });
    expect(listShops(s).items.some((x) => x.id === 5)).toBe(false);
    s = execute(s, {
      kind: "shopDecision",
      shopId: 5,
      approval: "APPROVED",
      reason: "Corrected demo application",
    });
    expect(listShops(s).items.some((x) => x.id === 5)).toBe(true);
  });

  it("failed atomic rescheduling leaves the original time and history unchanged", () => {
    const s = booked();
    const before = structuredClone(booking(s));
    expect(() =>
      execute(s, {
        kind: "reschedule",
        bookingId: before.id,
        startAt: `${nextDate(1)}T03:00:00+05:30`,
        staffId: 11,
      }),
    ).toThrow("original appointment is unchanged");
    expect(booking(s)).toEqual(before);
  });

  it("limits rescheduling to one change at least 3 hours ahead", () => {
    let s = booked();
    const slot = availability(s, 1, [101, 102], nextDate(2), 11)[0];
    if (!slot) throw new Error("No slot");
    s = execute(s, {
      kind: "reschedule",
      bookingId: "test-booking",
      startAt: slot.startAt,
      staffId: 11,
    });
    expect(booking(s).reschedules).toBe(1);
    expect(() =>
      execute(s, {
        kind: "reschedule",
        bookingId: "test-booking",
        startAt: slot.startAt,
        staffId: 11,
      }),
    ).toThrow("once");
  });

  it("holds pending capacity for a 15-minute approval window", () => {
    let s = booked();
    const b = booking(s);
    b.history[0] = `${new Date(Date.now() - 16 * 60000).toISOString()}|Appointment requested`;
    s = execute(s, { kind: "profile", name: "Demo", phone: "", preferences: true });
    expect(booking(s).status).toBe("EXPIRED");
  });

  it("does not mark no-show before the 15-minute grace period", () => {
    let s = booked();
    s = login(s, "OWNER");
    s = execute(s, { kind: "transition", bookingId: "test-booking", status: "CONFIRMED" });
    expect(() =>
      execute(s, {
        kind: "transition",
        bookingId: "test-booking",
        status: "NO_SHOW",
        reason: "Not here",
      }),
    ).toThrow("15-minute grace");
  });

  it("requires resolving conflicts before approving shop or staff blocks", () => {
    let s = booked();
    s = login(s, "OWNER");
    const b = booking(s);
    expect(() =>
      execute(s, {
        kind: "block",
        block: {
          id: "block",
          shopId: 1,
          staffId: 11,
          startAt: b.startAt,
          endAt: b.endAt,
          reason: "Leave",
          status: "APPROVED",
        },
      }),
    ).toThrow("Resolve");
  });

  it("persists notification read state in the returned domain state", () => {
    let s = booked();
    const n = s.notices.find((x) => x.userId === 1);
    if (!n) throw new Error("No notification");
    s = execute(s, { kind: "readNotice", id: n.id });
    expect(s.notices.find((x) => x.id === n.id)?.read).toBe(true);
  });

  it("stores an admin resolution visible in the customer’s support history", () => {
    let s = login(seed(), "CUSTOMER");
    s = execute(s, {
      kind: "ticket",
      subject: "Appointment help",
      category: "Appointment",
      description: "Test ticket",
    });
    const t = s.tickets[0];
    if (!t) throw new Error("No ticket");
    s = login(s, "ADMIN");
    s = execute(s, { kind: "resolveTicket", id: t.id, resolution: "Resolved in demo" });
    expect(s.tickets[0]?.status).toBe("RESOLVED");
    expect(s.tickets[0]?.resolution).toBe("Resolved in demo");
  });

  it("positive service price and duration are required", () => {
    const s = login(seed(), "OWNER");
    const v = s.shops[0]?.services[0];
    if (!v) throw new Error("No fixture");
    expect(() =>
      execute(s, { kind: "saveService", shopId: 1, service: { ...v, price: 0 } }),
    ).toThrow("positive");
    expect(() =>
      execute(s, { kind: "saveService", shopId: 1, service: { ...v, minutes: 0 } }),
    ).toThrow("positive");
  });

  it("uses the 7-day window, 30-minute notice and 15-minute start grid defaults", () => {
    const s = seed();
    expect(s.shops[0]?.window).toBe(7);
    expect(s.shops[0]?.notice).toBe(30);
    const rows = availability(s, 1, [101], nextDate(1));
    expect(rows.length).toBeGreaterThan(1);
    expect(
      new Date(rows[1]?.startAt ?? "").getTime() - new Date(rows[0]?.startAt ?? "").getTime(),
    ).toBe(15 * 60000);
    expect(availability(s, 1, [101], nextDate(7))).toEqual([]);
  });

  it("prevents self-suspension of the admin demo account", () => {
    const s = login(seed(), "ADMIN");
    expect(() =>
      execute(s, {
        kind: "userStatus",
        id: currentUser(s)?.id ?? 0,
        active: false,
        reason: "Test",
      }),
    ).toThrow("cannot suspend yourself");
  });

  it("offers no slots on a weekday the salon is closed", () => {
    let s = login(seed(), "OWNER");
    const shop = s.shops[0];
    if (!shop) throw new Error("shop");
    const day = nextDate(1);
    const hours = defaultWeek(9, 21).map((d, i) =>
      i === weekday(day) ? { ...d, open: false } : d,
    );
    s = execute(s, { kind: "saveShop", shop: { ...shop, hours } });
    expect(availability(s, 1, [101], day)).toHaveLength(0);
    expect(availability(s, 1, [101], nextDate(2)).length).toBeGreaterThan(0);
  });

  it("keeps appointments out of a break: a 30-minute service cannot start at 12:45 or 13:30 around a 13:00–14:00 break", () => {
    let s = login(seed(), "OWNER");
    const shop = s.shops[0];
    if (!shop) throw new Error("shop");
    const day = nextDate(1);
    s = execute(s, {
      kind: "saveShop",
      shop: {
        ...shop,
        hours: defaultWeek(9, 21).map((d) => ({ ...d, breakStart: 13, breakEnd: 14 })),
      },
    });
    const starts = availability(s, 1, [101], day).map((x) => x.startAt.slice(11, 16));
    expect(starts).toContain("12:30");
    expect(starts).not.toContain("12:45");
    expect(starts).not.toContain("13:30");
    expect(starts).toContain("14:00");
  });

  it("rejects a break outside the working day", () => {
    const s = login(seed(), "OWNER");
    const shop = s.shops[0];
    if (!shop) throw new Error("shop");
    expect(() =>
      execute(s, {
        kind: "saveShop",
        shop: {
          ...shop,
          hours: defaultWeek(9, 21).map((d) => ({ ...d, breakStart: 8, breakEnd: 10 })),
        },
      }),
    ).toThrow();
  });

  it("a part-day block hides only its hours and removing it frees them again", () => {
    let s = login(seed(), "OWNER");
    const day = nextDate(1);
    s = execute(s, {
      kind: "block",
      block: {
        id: "blk",
        shopId: 1,
        staffId: null,
        startAt: `${day}T13:00:00+05:30`,
        endAt: `${day}T15:00:00+05:30`,
        reason: "Training",
        status: "APPROVED",
      },
    });
    let starts = availability(s, 1, [101], day).map((x) => x.startAt.slice(11, 16));
    expect(starts).not.toContain("13:00");
    expect(starts).not.toContain("14:30");
    expect(starts).toContain("15:00");
    s = execute(s, { kind: "removeBlock", id: "blk" });
    starts = availability(s, 1, [101], day).map((x) => x.startAt.slice(11, 16));
    expect(starts).toContain("13:00");
  });

  it("only the owning salon can remove a block", () => {
    let s = login(seed(), "OWNER");
    const day = nextDate(1);
    s = execute(s, {
      kind: "block",
      block: {
        id: "blk",
        shopId: 1,
        staffId: null,
        startAt: `${day}T13:00:00+05:30`,
        endAt: `${day}T15:00:00+05:30`,
        reason: "Training",
        status: "APPROVED",
      },
    });
    s = execute(s, { kind: "login", email: "owner2@demo.local", password: "Demo123!" });
    expect(() => execute(s, { kind: "removeBlock", id: "blk" })).toThrow();
  });

  it("a simulated staff invitation creates a staff sign-in limited to that person", () => {
    let s = login(seed(), "OWNER");
    s = execute(s, {
      kind: "saveStaff",
      staff: {
        id: 999,
        shopId: 1,
        name: "Demo Invitee",
        serviceIds: [101],
        active: true,
        start: 9,
        end: 21,
        email: "invitee@demo.local",
      },
    });
    s = execute(s, { kind: "login", email: "invitee@demo.local", password: "Demo123!" });
    const u = currentUser(s);
    expect(u?.role).toBe("STAFF");
    expect(u?.staffId).toBe(999);
  });

  it("password reset gives the same result for unknown emails and changes a known one", () => {
    let s = seed();
    expect(() =>
      execute(s, { kind: "resetPassword", email: "nobody@demo.local", password: "NewPass123" }),
    ).not.toThrow();
    s = execute(s, { kind: "resetPassword", email: "customer@demo.local", password: "NewPass123" });
    expect(() =>
      execute(s, { kind: "login", email: "customer@demo.local", password: "Demo123!" }),
    ).toThrow();
    expect(
      currentUser(
        execute(s, { kind: "login", email: "customer@demo.local", password: "NewPass123" }),
      )?.email,
    ).toBe("customer@demo.local");
  });

  it("a support ticket can only link an appointment the sender can see", () => {
    let s = booked();
    s = execute(s, {
      kind: "ticket",
      subject: "Help",
      category: "Appointment",
      description: "Question",
      bookingId: "test-booking",
    });
    expect(s.tickets[0]?.bookingId).toBe("test-booking");
    s = execute(s, { kind: "login", email: "owner2@demo.local", password: "Demo123!" });
    expect(() =>
      execute(s, {
        kind: "ticket",
        subject: "x",
        category: "Other",
        description: "y",
        bookingId: "test-booking",
      }),
    ).toThrow();
  });

  it("filters and sorts shops by distance radius and multiple neighborhoods", () => {
    const s = seed();
    const nearby = listShops(s, { maxDistance: 2.0, sort: "distance" }).items;
    expect(nearby.map((x) => x.area)).toEqual(["Napier Town", "Wright Town"]);
    expect(shopDistance(nearby[0])).toBeLessThanOrEqual(shopDistance(nearby[1]));

    const multiArea = listShops(s, { area: "Napier Town,Vijay Nagar" }).items;
    expect(multiArea.map((x) => x.area).sort()).toEqual(["Napier Town", "Vijay Nagar"]);
  });

  it("AI visit planner strictly filters slots to the requested day and evening window", () => {
    const s = seed();
    const morningNow = new Date(`${nextDate(0)}T10:00:00+05:30`);
    const plan = planVisitIntent(s, "I have to go to a marriage today evening", morningNow);

    expect(plan.intent.occasion).toBe("Marriage / Celebration");
    expect(plan.intent.targetDate).toBe(indiaDate(morningNow));
    expect(plan.intent.timeWindow).toBe("evening");
    expect(plan.items.length).toBeGreaterThan(0);

    for (const item of plan.items) {
      expect(item.targetDate).toBe(indiaDate(morningNow));
      expect(item.shop.operational).toBe("ACTIVE");
      for (const slot of item.matchingSlots) {
        expect(slot.startAt.startsWith(indiaDate(morningNow))).toBe(true);
        const hour = Number(slot.startAt.slice(11, 13));
        expect(hour).toBeGreaterThanOrEqual(17);
      }
    }

    const tomorrowPlan = planVisitIntent(s, "Haircut and beard tomorrow morning", morningNow);
    expect(tomorrowPlan.intent.targetDate).toBe(nextDate(1, morningNow));
    expect(tomorrowPlan.intent.timeWindow).toBe("morning");
    expect(tomorrowPlan.items.length).toBeGreaterThan(0);
    for (const item of tomorrowPlan.items) {
      for (const slot of item.matchingSlots) {
        expect(slot.startAt.startsWith(nextDate(1, morningNow))).toBe(true);
        const hour = Number(slot.startAt.slice(11, 13));
        expect(hour).toBeLessThan(12);
      }
    }
  });

  it("validates SMS numbers and saves push/SMS reminder preferences for upcoming appointments", () => {
    let s = booked();
    const b = booking(s);

    expect(() =>
      execute(s, {
        kind: "bookingReminder",
        bookingId: b.id,
        enabled: true,
        channel: "SMS",
        leadMinutes: 60,
        phone: "123",
      }),
    ).toThrow("10-digit mobile number");

    s = execute(s, {
      kind: "bookingReminder",
      bookingId: b.id,
      enabled: true,
      channel: "BOTH",
      leadMinutes: 60,
      phone: "+91 98260 11223",
    });

    expect(booking(s).reminder?.channel).toBe("BOTH");
    expect(booking(s).reminder?.leadMinutes).toBe(60);
    expect(booking(s).reminder?.status).toBe("SCHEDULED");

    s = execute(s, {
      kind: "sendTestReminder",
      bookingId: b.id,
      channel: "BOTH",
    });

    expect(booking(s).reminder?.status).toBe("SENT");
    expect(s.notices[0]?.text).toContain("SMS & Push reminder:");
  });
});
