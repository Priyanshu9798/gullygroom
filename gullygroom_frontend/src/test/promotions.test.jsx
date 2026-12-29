import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { PromotionDetail, Unsubscribe } from "@/Promotions";
import { request } from "@/lib/api/client";

vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
function show(path, component) {
  const route = path.startsWith("/promotions/") ? "/promotions/:id" : "/unsubscribe";
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path={route} element={component} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});

it("shows withdrawn offers honestly without a booking action", async () => {
  request.mockResolvedValue({
    kind: "SALON",
    title: "Haircut offer",
    source: "Studio",
    code: "SAVE20",
    available: false,
    ends_at: "2026-12-31T00:00:00Z",
    salon_kind: "PERCENT",
    discount_bps: 2000,
    minimum_service_paise: 0,
    eligible_services: "Haircut",
    salon_slug: "studio",
  });
  show("/promotions/12", <PromotionDetail />);
  expect(
    await screen.findByText(
      "This offer is no longer available. Its details are shown for reference.",
    ),
  ).toBeInTheDocument();
  expect(screen.queryByRole("link", { name: "Explore salon" })).not.toBeInTheDocument();
});

it("requires a confirmation click before promotional unsubscribe POST", async () => {
  request.mockResolvedValue({ confirmationRequired: true });
  const token = "a".repeat(43);
  show(`/unsubscribe?token=${token}`, <Unsubscribe />);
  await screen.findByRole("button", { name: "Confirm unsubscribe" });
  expect(request).toHaveBeenCalledTimes(1);
  fireEvent.click(screen.getByRole("button", { name: "Confirm unsubscribe" }));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/promotions/unsubscribe",
      expect.objectContaining({ method: "POST", skipAuth: true }),
    ),
  );
});
