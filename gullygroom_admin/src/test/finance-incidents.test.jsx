import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import FinanceIncidents from "@/features/workspace/FinanceIncidents";
import { request, setAccessToken } from "@/lib/api/client";

const auth = vi.hoisted(() => ({ role: "ADMIN" }));
vi.mock("@/lib/api/client", () => ({ request: vi.fn(), setAccessToken: vi.fn() }));
vi.mock("@/lib/api/hooks", () => ({ useStore: () => ({}) }));
vi.mock("@/mocks/engine", () => ({ currentUser: () => ({ id: 1, role: auth.role }) }));
vi.mock("@/features/auth/AdminMfaGate", () => ({
  AdminReauthDialog: ({ open, onReauthenticated }) =>
    open ? (
      <button onClick={() => onReauthenticated("fresh-token")}>Complete fresh MFA</button>
    ) : null,
}));

const row = (id, status = "OPEN", recorded = false) => ({
  id,
  visit: `visit-${id}`,
  status,
  opened_at: "2026-12-28T10:00:00Z",
  settlement_recorded: recorded,
  refund_blocks: false,
  dispute_blocks: false,
});

function mount() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <FinanceIncidents monitoring={{ openReconciliationIncidents: 23 }} />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  auth.role = "ADMIN";
  request.mockImplementation(async (path) => {
    if (path.endsWith("beforeId=0"))
      return Array.from({ length: 50 }, (_, index) => row(100 - index));
    if (path.endsWith("beforeId=51")) return [row(51), row(50, "RESOLVED")];
    return {};
  });
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it("keeps the authoritative total distinct from loaded rows and paginates without duplicates", async () => {
  mount();
  expect(await screen.findByText(/Open incidents: 23/)).toBeVisible();
  expect(await screen.findByText("visit-100")).toBeVisible();
  fireEvent.click(screen.getByRole("button", { name: "Load older incidents" }));
  expect(await screen.findByText("visit-50")).toBeVisible();
  expect(screen.getAllByText("visit-51")).toHaveLength(1);
  expect(request).toHaveBeenCalledWith(
    "/admin/finance/reconciliation/incidents?limit=50&beforeId=51",
    expect.objectContaining({ signal: expect.any(AbortSignal) }),
  );
});

it("requires fresh MFA before the backend rechecks settlement evidence", async () => {
  request.mockImplementation(async (path) =>
    path.endsWith("beforeId=0") ? [row(7, "OPEN", true)] : {},
  );
  mount();
  await screen.findByText("visit-7");
  fireEvent.click(screen.getByRole("button", { name: "Recheck and resolve" }));
  expect(request.mock.calls.some(([path]) => path.endsWith("/resolve"))).toBe(false);
  fireEvent.click(screen.getByRole("button", { name: "Complete fresh MFA" }));
  await waitFor(() => expect(setAccessToken).toHaveBeenCalledWith("fresh-token"));
  expect(request).toHaveBeenCalledWith("/admin/finance/reconciliation/incidents/7/resolve", {
    method: "POST",
  });
});

it("does not fetch incidents for staff", () => {
  auth.role = "STAFF";
  mount();
  expect(request).not.toHaveBeenCalled();
});

it("filters only loaded rows and shows an empty loaded state", async () => {
  request.mockResolvedValueOnce([row(9, "OPEN")]);
  mount();
  await screen.findByText("visit-9");
  fireEvent.change(screen.getByLabelText("Show loaded rows"), { target: { value: "RESOLVED" } });
  expect(screen.getByText(/No resolved incidents in loaded rows/)).toBeVisible();
  expect(screen.getByText(/Open incidents: 23/)).toBeVisible();
});

it("offers retry after the incident list fails", async () => {
  request.mockRejectedValueOnce(new Error("offline")).mockResolvedValueOnce([]);
  mount();
  expect(await screen.findByRole("alert")).toHaveTextContent(/Could not load incidents/);
  fireEvent.click(screen.getByRole("button", { name: "Retry" }));
  expect(await screen.findByText(/No incidents in loaded rows/)).toBeVisible();
});
