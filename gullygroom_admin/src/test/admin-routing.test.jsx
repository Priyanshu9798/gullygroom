import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { AdminRoutes } from "@/App";
import { api } from "@/lib/api/client";

function renderRoutes(path = "/admin/dashboard") {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <AdminRoutes />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(async () => {
  await api.command({ kind: "reset" });
});

afterEach(() => cleanup());

describe("dedicated admin routes", () => {
  it("sends an unauthenticated visit to the admin sign-in screen", async () => {
    renderRoutes();
    expect(
      await screen.findByRole("heading", { name: "Good to see you again" }, { timeout: 5000 }),
    ).toBeVisible();
  });

  it("renders the admin overview for an authenticated administrator", async () => {
    await api.command({ kind: "demoLogin", role: "ADMIN" });
    renderRoutes();
    expect(await screen.findByRole("heading", { name: "Platform overview" })).toBeVisible();
    expect(screen.getByRole("heading", { name: "Action centre" })).toBeVisible();
    expect(screen.getByText("Monitoring is unavailable in demo mode.")).toBeVisible();
    expect(screen.getByText("Admin navigation")).toBeInTheDocument();
    const menu = screen.getByText("Admin navigation").closest("summary");
    expect(menu).toHaveAttribute("aria-controls", "workspace-mobile-links");
    expect(menu.tabIndex).toBe(0);
    expect(menu.closest("details")).not.toHaveAttribute("open");
    expect(menu).toHaveTextContent("Open menu");
    expect(
      screen
        .getByRole("navigation", { name: "More workspace options" })
        .querySelector('a[href="/admin/dashboard"]'),
    ).not.toBeNull();
  });

  it("keeps live finance and campaign controls inside the dedicated admin application", async () => {
    await api.command({ kind: "demoLogin", role: "ADMIN" });
    renderRoutes("/admin/campaigns");
    expect(await screen.findByRole("heading", { name: "Offers & referrals" })).toBeVisible();
    expect(screen.getByRole("heading", { name: "Create offer campaign" })).toBeVisible();
  });
});
