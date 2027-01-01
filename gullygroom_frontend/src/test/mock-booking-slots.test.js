import { beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("@/config/brand", async (original) => ({ ...(await original()), dataMode: "mock" }));

import { api } from "@/lib/api/client";
import { nextDate } from "@/config/brand";

describe("demo booking availability", () => {
  beforeEach(async () => {
    await api.command({ kind: "reset" });
  });

  it("returns seeded open times and respects a specific stylist", async () => {
    const date = nextDate(1);
    const anyStylist = await api.slots(1, [101], date);
    const selectedStylist = await api.slots(1, [101], date, 11);

    expect(anyStylist.length).toBeGreaterThan(0);
    expect(anyStylist.every((slot) => slot.startAt.startsWith(date))).toBe(true);
    expect(selectedStylist.length).toBeGreaterThan(0);
    expect(selectedStylist.every((slot) => Array.isArray(slot.eligibleStaffIds))).toBe(true);
    expect(selectedStylist.every((slot) => slot.eligibleStaffIds.includes(11))).toBe(true);
  });

  it("returns no times for an unserviceable combination or outside the booking window", async () => {
    expect(await api.slots(1, [9999], nextDate(1))).toEqual([]);
    expect(await api.slots(1, [101], nextDate(20))).toEqual([]);
  });
});
