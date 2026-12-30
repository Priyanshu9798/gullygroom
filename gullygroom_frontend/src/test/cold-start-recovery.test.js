import { afterEach, beforeEach, expect, it, vi } from "vitest";

vi.mock("@/config/brand", () => ({ dataMode: "http", apiBaseUrl: "/api/v1" }));

const json = (body, status = 200, retryAfter = "0") =>
  new Response(JSON.stringify(body), { status, headers: { "Retry-After": retryAfter } });
const csrf = { token: "fixture", headerName: "X-XSRF-TOKEN" };
let client;
let fetchMock;

function route(url) {
  if (url.endsWith("/auth/csrf")) return json(csrf);
  if (url.endsWith("/auth/logout")) return new Response(null, { status: 204 });
  if (url.endsWith("/auth/login")) return json({ accessToken: "new-session" });
  if (url.endsWith("/auth/refresh")) return json({}, 401);
  if (url.endsWith("/status")) return json({ status: "UP" });
  if (url.endsWith("/users/me"))
    return json({ id: 2, email: "new@example.test", role: "CUSTOMER", accountStatus: "ACTIVE" });
  if (url.endsWith("/shops")) return json([]);
  throw new Error("Unexpected request " + url);
}

beforeEach(async () => {
  vi.resetModules();
  fetchMock = vi.fn(async (url) => route(url));
  vi.stubGlobal("fetch", fetchMock);
  client = await import("@/lib/api/client");
});
afterEach(() => {
  vi.unstubAllGlobals();
});

it("recovers a safe read after HTTP 503", async () => {
  fetchMock.mockResolvedValueOnce(json({}, 503));
  await expect(client.request("/shops")).resolves.toEqual([]);
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith("/shops"))).toHaveLength(2);
});

it("exhausts bounded safe reads and recovers only after a manual retry", async () => {
  let attempts = 0;
  fetchMock.mockImplementation(async (url) => {
    if (url.endsWith("/status") && attempts++ < 7) return json({}, 503);
    return route(url);
  });
  await expect(client.refreshHttpWorkspace()).rejects.toMatchObject({ status: 503 });
  expect(client.snapshot().workspaceStatus).toBe("unavailable");
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith("/status"))).toHaveLength(7);
  await client.refreshHttpWorkspace();
  expect(client.snapshot().workspaceStatus).toBe("ready");
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith("/status"))).toHaveLength(8);
});

it("cancels an active cold-start retry on logout", async () => {
  fetchMock.mockImplementation(async (url) =>
    url.endsWith("/shops") ? json({}, 503, "30") : route(url),
  );
  const pending = client.request("/shops");
  await vi.waitFor(() =>
    expect(fetchMock.mock.calls.some(([url]) => url.endsWith("/shops"))).toBe(true),
  );
  await client.api.command({ kind: "logout" });
  await expect(pending).rejects.toMatchObject({ code: "SESSION_CHANGED" });
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith("/shops"))).toHaveLength(1);
  expect(client.snapshot().sessionId).toBeNull();
});

it("does not apply an old read after account change", async () => {
  fetchMock.mockImplementation(async (url) =>
    url.endsWith("/shops") ? json({}, 503, "30") : route(url),
  );
  const pending = client.request("/shops");
  await vi.waitFor(() =>
    expect(fetchMock.mock.calls.some(([url]) => url.endsWith("/shops"))).toBe(true),
  );
  await client.api.command({ kind: "login", email: "new@example.test", password: "fixture" });
  await expect(pending).rejects.toMatchObject({ code: "SESSION_CHANGED" });
  expect(client.snapshot().users[0].email).toBe("new@example.test");
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith("/shops"))).toHaveLength(1);
});

it("never automatically resends an ambiguous financial POST", async () => {
  fetchMock.mockImplementation(async (url) =>
    url.endsWith("/visits/payments/verify") ? json({}, 503) : route(url),
  );
  await expect(
    client.request("/visits/payments/verify", {
      method: "POST",
      body: "{}",
    }),
  ).rejects.toMatchObject({ status: 503 });
  expect(
    fetchMock.mock.calls.filter(([url]) => url.endsWith("/visits/payments/verify")),
  ).toHaveLength(1);
});

it("recovers a safe read after a transient network failure", async () => {
  fetchMock.mockRejectedValueOnce(new TypeError("connection reset"));
  await expect(client.request("/shops")).resolves.toEqual([]);
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith("/shops"))).toHaveLength(2);
});
