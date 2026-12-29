import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, render, screen, fireEvent, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";
import {
  api,
  request,
  refreshHttpWorkspace,
  snapshot,
  hydrateStore,
  loadOwnerBusinessHours,
} from "@/lib/api/client";
import { Admin } from "@/features/workspace/admin";
import { Owner } from "@/features/workspace/owner";
import { AuthPage } from "@/features/auth/auth";
import { RequireRole } from "@/features/auth/RequireRole";
import { Discovery, ShopDetail } from "@/features/public/catalog";
vi.mock("@/config/brand", async (importOriginal) => ({
  ...(await importOriginal()),
  dataMode: "http",
  apiBaseUrl: "/api/v1",
}));

const json = (body, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Retry-After": "0" } });
const csrf = { token: "fixture", headerName: "X-XSRF-TOKEN" };
const ownerShop = {
  id: 7,
  name: "Studio",
  status: "DRAFT",
  version: 4,
  shopType: "GENTS",
  address: { addressLine1: "Road", postalCode: "482001", locality: "Town" },
};
let role, fetchMock;
function route(url) {
  if (url.endsWith("/status")) return json({ status: "UP" });
  if (url.endsWith("/csrf")) return json(csrf);
  if (url.endsWith("/refresh") || url.endsWith("/login")) return json({ accessToken: "test" });
  if (url.endsWith("/me"))
    return json({ id: 1, fullName: "Sample", role, accountStatus: "ACTIVE" });
  if (url.includes("/admin/shops?")) return json({ items: null });
  if (url.endsWith("/owner/shops")) return json([ownerShop]);
  if (url.endsWith("/business-hours")) return json([]);
  if (url.endsWith("/logout")) return new Response(null, { status: 204 });
  throw Error("Unexpected request " + url);
}
function show(component) {
  return render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>{component}</MemoryRouter>
    </QueryClientProvider>,
  );
}
beforeEach(() => {
  role = "ADMIN";
  fetchMock = vi.fn(async (url) => route(url));
  vi.stubGlobal("fetch", fetchMock);
});
afterEach(async () => {
  cleanup();
  fetchMock.mockReset().mockImplementation(async (url) => route(url));
  await api.command({ kind: "logout" });
  vi.unstubAllGlobals();
});
it("keeps sign-in available when anonymous session refresh fails", async () => {
  fetchMock
    .mockResolvedValueOnce(json({}, 503))
    .mockResolvedValueOnce(json({ status: "UP" }))
    .mockResolvedValueOnce(json(csrf))
    .mockResolvedValueOnce(json({}, 401));
  show(<AuthPage />);
  expect(screen.getByLabelText("Email address", { exact: true })).toBeVisible();
  expect(screen.getByLabelText("Password", { exact: true })).toBeVisible();
  expect(await screen.findByPlaceholderText("you@example.com")).toBeVisible();
  expect(snapshot().sessionId).toBeNull();
});
it("renders admin without audit or page items", async () => {
  hydrateStore();
  await refreshHttpWorkspace();
  show(<Admin view="dashboard" />);
  expect(screen.getByText(/Audit history is not available/)).toBeVisible();
  expect(snapshot().shops).toEqual([]);
});
it("renders the owner dashboard without requesting hours for any salon", async () => {
  role = "OWNER";
  await refreshHttpWorkspace();
  expect(snapshot().shops[0]).toMatchObject({
    numericId: 7,
    statusVersion: 4,
    address: "Road",
    pincode: "482001",
  });
  show(<Owner view="dashboard" />);
  expect(screen.getByText(/Studio #7/)).toBeVisible();
  expect(fetchMock.mock.calls.some(([url]) => url.endsWith("/business-hours"))).toBe(false);
});
it("loads hours only for the selected salon and keeps settings gated while they load", async () => {
  role = "OWNER";
  let finishHours;
  const pendingHours = new Promise((resolve) => {
    finishHours = resolve;
  });
  fetchMock.mockImplementation(async (url) => {
    if (url.endsWith("/owner/shops"))
      return json([ownerShop, { ...ownerShop, id: 8, name: "Other" }]);
    if (url.endsWith("/7/business-hours")) return pendingHours;
    return route(url);
  });
  await refreshHttpWorkspace();
  show(<Owner view="settings" />);
  expect(screen.getByText(/Loading business hours/)).toBeVisible();
  await waitFor(() =>
    expect(fetchMock.mock.calls.some(([url]) => url.endsWith("/7/business-hours"))).toBe(true),
  );
  expect(fetchMock.mock.calls.some(([url]) => url.endsWith("/8/business-hours"))).toBe(false);
  finishHours(json([]));
  await waitFor(() => expect(screen.queryByText(/Loading business hours/)).toBeNull());
});
it("blocks access to another role", async () => {
  role = "CUSTOMER";
  await refreshHttpWorkspace();
  show(
    <RequireRole role="ADMIN">
      <p>Private data</p>
    </RequireRole>,
  );
  expect(screen.queryByText("Private data")).toBeNull();
});
it("shares CSRF and refresh with Web Locks enabled", async () => {
  const lock = vi.fn(async (_, fn) => fn());
  vi.stubGlobal("navigator", { locks: { request: lock } });
  await Promise.all([refreshHttpWorkspace(), refreshHttpWorkspace()]);
  fetchMock.mockResolvedValueOnce(json({}, 401)).mockResolvedValueOnce(json({}, 401));
  await Promise.all([request("/users/me"), request("/users/me")]);
  expect(lock).toHaveBeenCalledTimes(2);
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith("/refresh"))).toHaveLength(2);
});
it.each([403, 503])("does not replay login on %i", async (status) => {
  fetchMock
    .mockResolvedValueOnce(json(csrf))
    .mockResolvedValueOnce(json({ code: "DENIED", detail: "Rejected" }, status));
  await expect(api.command({ kind: "login" })).rejects.toMatchObject({ status, code: "DENIED" });
  expect(fetchMock).toHaveBeenCalledTimes(2);
  expect(fetchMock.mock.calls[1][1].headers.get(csrf.headerName)).toBe(csrf.token);
});
it("blocks mutations without CSRF metadata", async () => {
  fetchMock.mockResolvedValueOnce(json({}));
  await expect(api.command({ kind: "login" })).rejects.toMatchObject({
    code: "CSRF_CONFIGURATION_ERROR",
  });
  expect(fetchMock).toHaveBeenCalledTimes(1);
});
it("bounds persistent outages", async () => {
  fetchMock.mockImplementation(async () => json({}, 503));
  await expect(request("/shops")).rejects.toMatchObject({ status: 503 });
  expect(fetchMock).toHaveBeenCalledTimes(7);
});
it("cancels during backoff", async () => {
  const c = new AbortController();
  fetchMock.mockResolvedValueOnce(new Response(null, { status: 503 }));
  const pending = request("/shops", { signal: c.signal });
  await Promise.resolve();
  c.abort();
  await expect(pending).rejects.toMatchObject({ name: "AbortError" });
  expect(fetchMock).toHaveBeenCalledTimes(1);
});
it("filters drafts and tolerates missing public fields", async () => {
  fetchMock.mockResolvedValueOnce(
    json({
      items: [null, { slug: "secret", status: "DRAFT" }, { slug: "studio", name: "Studio" }],
    }),
  );
  show(<Discovery />);
  expect(await screen.findByText("Studio")).toBeVisible();
  const guestSave = screen.getByRole("button", { name: "Sign in to save Studio" });
  fireEvent.click(guestSave);
  expect(guestSave).toHaveAttribute("aria-pressed", "false");
  expect(screen.queryByRole("button", { name: "Remove Studio from saved" })).toBeNull();
  localStorage.removeItem("gullygroom-favorites-v1");
  expect(screen.queryByText("secret")).toBeNull();
  expect(fetchMock).toHaveBeenCalledTimes(1);
});
it("renders public detail without hours or coordinates", async () => {
  fetchMock.mockResolvedValueOnce(json({ slug: "studio", name: "Studio" }));
  show(<ShopDetail id="studio" />);
  expect(await screen.findByText("Hours unavailable")).toBeVisible();
});
it("preserves the draft ID if the address update fails", async () => {
  const created = vi.fn();
  fetchMock.mockImplementation(async (url, options) => {
    if (url.endsWith("/address")) return json({}, 503);
    if (url.endsWith("/owner/shops") && options.method === "POST") return json(ownerShop);
    return route(url);
  });
  await expect(
    api.command({
      kind: "saveShop",
      shop: { name: "Studio", address: "Road", pincode: "482001" },
      onCreated: created,
    }),
  ).rejects.toMatchObject({ status: 503 });
  expect(created).toHaveBeenCalledWith(expect.objectContaining({ numericId: 7 }));
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith("/owner/shops"))).toHaveLength(1);
});
it.each(["CUSTOMER", "OWNER", "ADMIN"])("logs in and clears the %s session", async (userRole) => {
  role = userRole;
  await api.command({ kind: "login", email: "user@example.test", password: "fixture" });
  expect(snapshot().users[0].role).toBe(role);
  expect(
    fetchMock.mock.calls.find(([url]) => url.endsWith("/login"))[1].headers.has("Authorization"),
  ).toBe(false);
  await api.command({ kind: "logout" });
  expect(snapshot()).toMatchObject({ sessionId: null, users: [], shops: [] });
});
it("updates with the server version, saves hours and submits once", async () => {
  role = "OWNER";
  await refreshHttpWorkspace();
  const shop = snapshot().shops[0];
  fetchMock.mockClear().mockImplementation(async (url, options) => {
    if (options.method && options.method !== "GET") return json({});
    return route(url);
  });
  await api.command({
    kind: "saveShop",
    shop: {
      ...shop,
      pincode: "482002",
      hours: (await loadOwnerBusinessHours(7)).map((day, i) => ({ ...day, open: i === 1 })),
    },
    submit: true,
  });
  const writes = fetchMock.mock.calls.filter(([, opts]) => opts.method && opts.method !== "GET");
  expect(writes.map(([url]) => url)).toEqual([
    "/api/v1/owner/shops/7",
    "/api/v1/owner/shops/7/address",
    "/api/v1/owner/shops/7/business-hours",
    "/api/v1/owner/shops/7/submit",
  ]);
  expect(JSON.parse(writes[0][1].body).version).toBe(4);
  expect(JSON.parse(writes[1][1].body).postalCode).toBe("482002");
  expect(JSON.parse(writes[2][1].body).days[1].closed).toBe(false);
});
it.each([
  ["APPROVED", "approve"],
  ["REJECTED", "reject"],
])("posts an admin %s decision with a reason", async (approval, endpoint) => {
  await refreshHttpWorkspace();
  fetchMock.mockImplementation(async (url) =>
    url.endsWith("/" + endpoint) ? json({}) : route(url),
  );
  await api.command({ kind: "shopDecision", shopId: 7, approval, reason: "Reviewed" });
  expect(fetchMock).toHaveBeenCalledWith(
    "/api/v1/admin/shops/7/" + endpoint,
    expect.objectContaining({ method: "POST", body: JSON.stringify({ reason: "Reviewed" }) }),
  );
});
it("never resends a create when the gateway times out", async () => {
  fetchMock.mockImplementation(async (url) =>
    url.endsWith("/owner/shops") ? json({}, 504) : route(url),
  );
  await expect(api.command({ kind: "saveShop", shop: { name: "Salon" } })).rejects.toMatchObject({
    status: 504,
  });
  expect(fetchMock.mock.calls.filter(([, o]) => o.method === "POST")).toHaveLength(1);
});
it("reacquires a token after the browser cookie changes", async () => {
  document.cookie = "XSRF-TOKEN=fixture; path=/";
  fetchMock.mockImplementation(async (url) => (url.endsWith("/csrf") ? json(csrf) : json({})));
  await request("/auth/register", { method: "POST", skipAuth: true });
  document.cookie = "XSRF-TOKEN=changed; path=/";
  fetchMock.mockImplementation(async (url) =>
    url.endsWith("/csrf") ? json({ ...csrf, token: "changed" }) : json({}),
  );
  await request("/auth/register", { method: "POST", skipAuth: true });
  expect(fetchMock.mock.calls.at(-1)[1].headers.get(csrf.headerName)).toBe("changed");
  document.cookie = "XSRF-TOKEN=;max-age=0;path=/";
});
it("blocks simultaneous draft creates across mounted forms", async () => {
  fetchMock.mockImplementation(async (url) =>
    url.endsWith("/owner/shops") ? json({}, 504) : route(url),
  );
  const draft = { kind: "saveShop", shop: { name: "Salon" } };
  const results = await Promise.allSettled([api.command(draft), api.command(draft)]);
  expect(results[1].reason.code).toBe("SAVE_PENDING");
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith("/owner/shops"))).toHaveLength(1);
});
it("prevents incomplete submission before creating a draft", async () => {
  await expect(
    api.command({ kind: "saveShop", submit: true, shop: { name: "Studio", hours: [] } }),
  ).rejects.toMatchObject({ code: "VALIDATION_ERROR" });
  expect(fetchMock).not.toHaveBeenCalled();
});
it("shows empty discovery after a successful empty response", async () => {
  fetchMock.mockResolvedValueOnce(json({ items: [], totalElements: 0 }));
  show(<Discovery />);
  expect(await screen.findByText("No salons found.")).toBeVisible();
});
it("keeps the authenticated user after a temporary refresh failure", async () => {
  await refreshHttpWorkspace();
  fetchMock.mockImplementation(async (url) =>
    url.endsWith("/csrf") ? json(csrf) : json({}, url.endsWith("/refresh") ? 503 : 401),
  );
  await expect(request("/users/me")).rejects.toMatchObject({ status: 503 });
  expect(snapshot().sessionId).toBe(1);
});

function fixtureMfaToken(verified) {
  return [
    btoa(JSON.stringify({ alg: "RS256", typ: "JWT" })),
    btoa(
      JSON.stringify({
        sub: "1",
        role: "ADMIN",
        mfa_verified: verified,
      }),
    ),
    "fixture-signature",
  ].join(".");
}

it("MFA pending admin cannot hydrate privileged workspace", async () => {
  role = "ADMIN";
  fetchMock.mockImplementation(async (url) => {
    if (url.endsWith("/login") || url.endsWith("/refresh")) {
      return json({ accessToken: fixtureMfaToken(false) });
    }
    return route(url);
  });

  await api.command({
    kind: "login",
    email: "admin@example.test",
    password: "fixture",
  });

  expect(snapshot().mfaPending).toBe(true);
  expect(snapshot().shops).toEqual([]);
  expect(fetchMock.mock.calls.some(([url]) => url.includes("/admin/shops"))).toBe(false);
});

it("MFA verified admin can hydrate privileged workspace", async () => {
  role = "ADMIN";
  fetchMock.mockImplementation(async (url) => {
    if (url.endsWith("/login") || url.endsWith("/refresh")) {
      return json({ accessToken: fixtureMfaToken(true) });
    }
    return route(url);
  });

  await api.command({
    kind: "login",
    email: "admin@example.test",
    password: "fixture",
  });

  expect(snapshot().mfaPending).toBe(false);
  expect(fetchMock.mock.calls.some(([url]) => url.includes("/admin/shops"))).toBe(true);
});
