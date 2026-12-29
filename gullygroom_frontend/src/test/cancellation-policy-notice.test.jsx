import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { CancellationPolicyNotice } from "../Visits";
import { request } from "@/lib/api/client";

vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));

function mount() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <CancellationPolicyNotice slug="studio" />
    </QueryClientProvider>,
  );
}

afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});

it("shows the customer-safe effective policy as terms rather than a refund quote", async () => {
  request.mockResolvedValue({ revision: 3, freeBeforeMinutes: 120, lateDeductionPaise: 450 });
  mount();
  expect(await screen.findByText(/at least 120 minutes/)).toBeVisible();
  expect(screen.getByText(/₹4\.50/)).toBeVisible();
  expect(screen.getByText(/not a refund quote/)).toBeVisible();
  expect(request).toHaveBeenCalledWith(
    "/visits/cancellation-policy?slug=studio",
    expect.objectContaining({ cache: "no-store" }),
  );
});

it("shows an unavailable state and retry when the authoritative read fails", async () => {
  request
    .mockRejectedValueOnce(new Error("offline"))
    .mockResolvedValueOnce({ revision: 1, freeBeforeMinutes: 60, lateDeductionPaise: 0 });
  mount();
  expect(await screen.findByRole("alert")).toHaveTextContent(/terms are unavailable/);
  fireEvent.click(screen.getByRole("button", { name: "Retry" }));
  expect(await screen.findByText(/at least 60 minutes/)).toBeVisible();
});
