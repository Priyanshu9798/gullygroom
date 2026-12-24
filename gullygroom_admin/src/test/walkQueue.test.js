import { it, expect, afterEach, vi } from "vitest";
import { draft, sanitizeQueues, localStart } from "../walkQueue";
const row = {
  id: crypto.randomUUID(),
  name: "Private guest",
  phone: "123456789",
  method: "CASH",
  offline: true,
  pick: {
    shop: 1,
    chair: 1,
    staff: 2,
    services: [3],
    mode: "SPECIFIC",
    start: "2027-01-01T03:30:00Z",
  },
};
afterEach(() => localStorage.clear());
it("removes legacy contact fields across scopes and rejects cross-shop records", () => {
  for (const scope of ["first", "second"])
    localStorage.setItem("visitQueue." + scope + ".1", JSON.stringify([row]));
  sanitizeQueues();
  expect(JSON.stringify(localStorage)).not.toMatch(/Private guest|123456789/);
  expect(draft(row, 1).id).toBe(row.id);
  expect(() => draft(row, 2)).toThrow();
});
it("recovers malformed storage and expires old drafts", () => {
  localStorage.setItem("visitQueue.a.1", "{");
  localStorage.setItem("visitQueue.b.1", JSON.stringify([{ ...row, created: 0 }]));
  expect(sanitizeQueues()).toBeTruthy();
  expect(localStorage.length).toBe(0);
});
it("renders the instant once in IST", () => expect(localStart(row.pick.start)).toMatch(/09:00/));

it("warns when the browser denies all queue access and sanitizes after access returns", () => {
  const key = "visitQueue.private.1";
  localStorage.setItem(key, JSON.stringify([row]));
  try {
    vi.stubGlobal(
      "localStorage",
      new Proxy(
        {},
        {
          ownKeys() {
            throw new DOMException("denied", "SecurityError");
          },
        },
      ),
    );
    expect(sanitizeQueues()).toMatch(/Storage unavailable/);
  } finally {
    vi.unstubAllGlobals();
  }
  expect(sanitizeQueues()).toBe("");
  const restored = JSON.parse(localStorage.getItem(key));
  expect(restored[0].id).toBe(row.id);
  expect(restored[0]).not.toHaveProperty("phone");
  expect(restored[0]).not.toHaveProperty("name");
});
