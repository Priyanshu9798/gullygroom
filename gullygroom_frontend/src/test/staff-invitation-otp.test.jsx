import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";
import { MyTeam } from "@/features/operations/panels";
import { request } from "@/lib/api/client";

vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
vi.mock("sonner", () => ({ toast: { success: vi.fn(), error: vi.fn() } }));
vi.mock("@/features/workspace/layout", () => ({
  Workspace: ({ children }) => <div>{children}</div>,
}));

const invitation = {
  id: "6b093826-cd84-4898-b8f0-1f70382739f8",
  salon: "Synthetic Salon",
  expires_at: "2030-12-30T10:00:00Z",
};

function show() {
  request.mockImplementation(async (path) => {
    if (path === "/staff/memberships") return [];
    if (path === "/staff/invitations") return [invitation];
    return { id: invitation.id, deliveryStatus: "QUEUED" };
  });
  render(
    <MemoryRouter>
      <QueryClientProvider
        client={
          new QueryClient({
            defaultOptions: { queries: { retry: false } },
          })
        }
      >
        <MyTeam />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});

it("submits a leading-zero six-digit OTP for the selected invitation", async () => {
  show();
  fireEvent.change(await screen.findByLabelText("Six-digit invitation code"), {
    target: { value: "000042" },
  });
  fireEvent.change(screen.getByLabelText("Public display name"), { target: { value: "Stylist" } });
  fireEvent.click(screen.getByText("Join salon"));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/staff/invitations/accept",
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({
          otp: "000042",
          displayName: "Stylist",
          invitation: invitation.id,
        }),
      }),
    ),
  );
});

it("requests a new code without sending the previous OTP", async () => {
  show();
  fireEvent.click(await screen.findByText("Request a new code"));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      `/staff/invitations/${invitation.id}/resend`,
      expect.objectContaining({ method: "POST" }),
    ),
  );
});
