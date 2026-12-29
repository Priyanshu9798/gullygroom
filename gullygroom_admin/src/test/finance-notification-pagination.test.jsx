import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import FinanceDashboard from "@/features/workspace/FinanceDashboard";
import { request } from "@/lib/api/client";

const auth = vi.hoisted(() => ({ role: "ADMIN" }));

vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
vi.mock("@/lib/api/hooks", () => ({ useStore: () => ({}) }));
vi.mock("@/mocks/engine", () => ({ currentUser: () => ({ id: 1, role: auth.role }) }));

const notice = (id, read_at = null) => ({
  id,
  title: `Exception ${id}`,
  message: `Recorded exception ${id}`,
  created: "2026-12-28T10:00:00Z",
  read_at,
});

function renderDashboard() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <FinanceDashboard />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  auth.role = "ADMIN";
  request.mockImplementation(async (path) => {
    if (path === "/notifications?before=0") return { rows: [notice(20), notice(19)], more: true };
    if (path === "/notifications?before=19") return { rows: [notice(19), notice(18)], more: false };
    if (
      path === "/admin/finance/route-accounts" ||
      path === "/admin/finance/settlements?limit=100" ||
      path === "/admin/finance/disputes?limit=100" ||
      path === "/admin/finance/ledger"
    )
      return [];
    return {};
  });
});

it("does not request financial notifications for a non-administrator", async () => {
  auth.role = "STAFF";
  renderDashboard();
  await screen.findByRole("heading", { name: "Finance & settlement" });
  expect(request.mock.calls.some(([path]) => path.startsWith("/notifications?"))).toBe(false);
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it("loads older financial notifications using a stable cursor without duplicate rows", async () => {
  renderDashboard();
  expect(await screen.findByText("Exception 20")).toBeVisible();
  fireEvent.click(screen.getByRole("button", { name: "Load more notifications" }));
  expect(await screen.findByText("Exception 18")).toBeVisible();
  expect(screen.getAllByText("Exception 19")).toHaveLength(1);
  expect(request).toHaveBeenCalledWith(
    "/notifications?before=19",
    expect.objectContaining({ signal: expect.any(AbortSignal) }),
  );
  expect(screen.queryByRole("button", { name: "Load more notifications" })).not.toBeInTheDocument();
});

it("marks an older-page notice as read and refreshes the loaded notification query", async () => {
  let read = false;
  request.mockImplementation(async (path) => {
    if (path === "/notifications?before=0") return { rows: [notice(20), notice(19)], more: true };
    if (path === "/notifications?before=19")
      return { rows: [notice(18, read ? "2026-12-28T11:00:00Z" : null)], more: false };
    if (path === "/notifications/18/read") {
      read = true;
      return {};
    }
    if (
      path === "/admin/finance/route-accounts" ||
      path === "/admin/finance/settlements?limit=100" ||
      path === "/admin/finance/disputes?limit=100" ||
      path === "/admin/finance/ledger"
    )
      return [];
    return {};
  });
  renderDashboard();
  await screen.findByText("Exception 20");
  fireEvent.click(screen.getByRole("button", { name: "Load more notifications" }));
  await screen.findByText("Exception 18");
  fireEvent.click(screen.getAllByRole("button", { name: "Mark as read" }).at(-1));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith("/notifications/18/read", { method: "POST" }),
  );
  await waitFor(() =>
    expect(screen.getAllByRole("button", { name: "Mark as read" })).toHaveLength(2),
  );
});
