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
    expect(await screen.findByRole("heading", { name: "Good to see you again" })).toBeVisible();
  });

  it("renders the admin overview for an authenticated administrator", async () => {
    await api.command({ kind: "demoLogin", role: "ADMIN" });
    renderRoutes();
    expect(
      await screen.findByRole("heading", { name: "The marketplace, at a glance" }),
    ).toBeVisible();
  });

  it("keeps live finance and campaign controls inside the dedicated admin application", async () => {
    await api.command({ kind: "demoLogin", role: "ADMIN" });
    renderRoutes("/admin/campaigns");
    expect(await screen.findByRole("heading", { name: "Offers & referrals" })).toBeVisible();
    expect(screen.getByRole("heading", { name: "Create offer campaign" })).toBeVisible();
  });
});
