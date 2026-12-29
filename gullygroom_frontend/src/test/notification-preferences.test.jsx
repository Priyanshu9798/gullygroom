import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NotificationPreferences } from "@/features/workspace/NotificationPreferences";
import { request } from "@/lib/api/client";

const actor = vi.hoisted(() => ({ id: 7 }));
vi.mock("@/config/brand", () => ({ dataMode: "http" }));
vi.mock("@/lib/api/client", () => ({
  request: vi.fn(),
  snapshot: () => ({ sessionId: actor.id }),
}));
vi.mock("sonner", () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const disabled = {
  favouriteOffers: false,
  platformOffers: false,
  promotionalEmail: false,
  appointmentReminders: true,
  reviewReminders: false,
};
function show() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <NotificationPreferences customerId={actor.id} />
    </QueryClientProvider>,
  );
}
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
  actor.id = 7;
});

it("loads persisted promotional defaults without enabling them", async () => {
  request.mockResolvedValue(disabled);
  show();
  expect(await screen.findByLabelText(/Favourite salon offers/)).not.toBeChecked();
  expect(screen.getByLabelText(/GullyGroom offers/)).not.toBeChecked();
  expect(screen.getByLabelText(/Promotional emails/)).not.toBeChecked();
  await waitFor(() => expect(screen.getByLabelText(/Appointment reminders/)).toBeChecked());
});

it("persists an explicit choice and never displays success before the response", async () => {
  let finish;
  request
    .mockResolvedValue({ ...disabled, favouriteOffers: true })
    .mockResolvedValueOnce(disabled)
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    );
  show();
  const toggle = await screen.findByLabelText(/Favourite salon offers/);
  fireEvent.click(toggle);
  expect(toggle).not.toBeChecked();
  expect(toggle).toBeDisabled();
  await waitFor(() => expect(finish).toBeTypeOf("function"));
  finish({ ...disabled, favouriteOffers: true });
  await waitFor(() => expect(toggle).toBeChecked());
  expect(request).toHaveBeenCalledWith(
    "/users/me/notification-preferences",
    expect.objectContaining({ method: "PATCH", body: JSON.stringify({ favouriteOffers: true }) }),
  );
});

it("retains the saved state after a failed update", async () => {
  request
    .mockResolvedValue(disabled)
    .mockResolvedValueOnce(disabled)
    .mockRejectedValueOnce(new Error("offline"));
  show();
  const toggle = await screen.findByLabelText(/Promotional emails/);
  fireEvent.click(toggle);
  await waitFor(() =>
    expect(screen.getByText("Your last change was not saved.")).toBeInTheDocument(),
  );
  expect(toggle).not.toBeChecked();
});

it("does not make essential updates editable", async () => {
  request.mockResolvedValue(disabled);
  show();
  await screen.findByText(/Essential notifications remain enabled/);
  expect(screen.queryByRole("checkbox", { name: /essential/i })).not.toBeInTheDocument();
});
