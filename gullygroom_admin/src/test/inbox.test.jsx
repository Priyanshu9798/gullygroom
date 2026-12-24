import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, expect, it, vi } from "vitest";
import Notifications from "../Notifications";
import { request } from "@/lib/api/client";
vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
vi.mock("@/lib/api/hooks", () => ({
  useStore: () => ({ users: [{ id: 7, active: true }], sessionId: 7 }),
}));
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});
it("reads scoped pages and sends no recipient override", async () => {
  let read = false;
  request.mockImplementation(async (path) => {
    if (path === "/notifications/9/read") {
      read = true;
      return {};
    }
    if (path === "/notifications?before=9") return { rows: [], more: false, reminders: true };
    return {
      rows: [
        {
          id: 9,
          read_at: read ? "now" : null,
          created: "2026-01-01T00:00:00Z",
          title: "Appointment confirmed",
          message: "Studio",
          link: "/staff/bookings/ref",
        },
      ],
      more: true,
      reminders: true,
    };
  });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <Notifications />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  expect(await screen.findByRole("link", { name: "View appointment" })).toHaveAttribute(
    "href",
    "/staff/bookings/ref",
  );
  fireEvent.click(screen.getByText("Mark as read"));
  await waitFor(() => expect(screen.getByText(/^Read ·/)).toBeVisible());
  expect(request).toHaveBeenCalledWith("/notifications/9/read", { method: "POST" });
  fireEvent.click(screen.getByText("Older"));
  expect(await screen.findByText("No notifications yet.")).toBeVisible();
});
