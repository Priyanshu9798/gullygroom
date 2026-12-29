import { cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, expect, it, vi } from "vitest";
import Notifications from "../Notifications";
import { request } from "@/lib/api/client";

const actor = vi.hoisted(() => ({ role: "CUSTOMER" }));
vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
vi.mock("@/lib/api/hooks", () => ({ useStore: () => ({ sessionId: 7 }) }));
vi.mock("@/mocks/engine", () => ({ currentUser: () => ({ id: 7, role: actor.role }) }));
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
  actor.role = "CUSTOMER";
});

function show() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <Notifications />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

it("shows a verified server amount and an authenticated booking link", async () => {
  request.mockImplementation(async (path) =>
    path.startsWith("/notifications?before=")
      ? {
          rows: [
            {
              id: 1,
              event: "PAYMENT_VERIFIED",
              title: "Payment verified",
              message: "Your payment has been verified.",
              amount_paise: 49900,
              created: "2026-12-29T10:00:00Z",
              link: "/account/bookings/abc",
            },
          ],
          more: false,
          reminders: true,
          optional: { review: false, rebook: false },
        }
      : { rows: [], more: false },
  );
  show();
  expect(await screen.findByText(/₹499\.00/)).toBeVisible();
  expect(screen.getByRole("link", { name: "View appointment" })).toHaveAttribute(
    "href",
    "/account/bookings/abc",
  );
});

it("shows unresolved refund without a success claim", async () => {
  request.mockImplementation(async (path) =>
    path.startsWith("/notifications?before=")
      ? {
          rows: [
            {
              id: 2,
              event: "REFUND_REVIEW",
              title: "Refund under review",
              message: "Your refund is under review.",
              created: "2026-12-29T10:00:00Z",
            },
          ],
          more: false,
          reminders: true,
          optional: { review: false, rebook: false },
        }
      : { rows: [], more: false },
  );
  show();
  expect(await screen.findByText("Refund under review")).toBeVisible();
  expect(screen.queryByText("Refund processed")).not.toBeInTheDocument();
});
