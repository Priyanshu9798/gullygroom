import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import PlatformSettings from "@/features/workspace/PlatformSettings";
import { request, setAccessToken } from "@/lib/api/client";

vi.mock("@/lib/api/client", () => ({ request: vi.fn(), setAccessToken: vi.fn() }));
vi.mock("@/features/workspace/layout", () => ({
  Workspace: ({ children }) => <div>{children}</div>,
}));
vi.mock("@/features/auth/AdminMfaGate", () => ({
  AdminReauthDialog: ({ open, onReauthenticated }) =>
    open ? (
      <button onClick={() => onReauthenticated("fresh-token")}>Complete fresh MFA</button>
    ) : null,
}));

const global = {
  shopId: null,
  revision: 4,
  model: "CUSTOMER_PLUS_COMMISSION",
  paymentMode: "SPLIT",
  customerFeePaise: 500,
  commissionMinimumPaise: 100,
  commissionRateBps: 500,
  combinedMinimumPaise: 100,
  customerAllocationBps: 5000,
  minimumServicePaise: 1000,
};

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

it("loads existing policies and requires a fresh MFA token before a booking setting write", async () => {
  request.mockImplementation(async (path, options) => {
    if (options?.method === "PUT") return { revision: 2 };
    if (path === "/admin/platform-settings")
      return { revision: 1, paymentMinutes: 10, approvalMinutes: 10 };
    if (path === "/admin/pricing") return [global];
    if (path === "/admin/platform-settings/history") return [];
    throw new Error("Unexpected route");
  });
  render(<PlatformSettings />);
  expect(await screen.findByText(/Revision 1/)).toBeVisible();
  fireEvent.change(screen.getAllByLabelText("Reason")[0], {
    target: { value: "Reviewed deadline" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Review booking change with MFA" }));
  expect(request).not.toHaveBeenCalledWith(
    "/admin/platform-settings",
    expect.objectContaining({ method: "PUT" }),
  );
  fireEvent.click(screen.getByRole("button", { name: "Complete fresh MFA" }));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/admin/platform-settings",
      expect.objectContaining({
        method: "PUT",
        body: expect.stringContaining("Reviewed deadline"),
      }),
    ),
  );
  expect(setAccessToken).toHaveBeenCalledWith("fresh-token");
});

it("does not offer a write when authoritative settings cannot load", async () => {
  request.mockRejectedValue(new Error("Settings unavailable"));
  render(<PlatformSettings />);
  expect(await screen.findByRole("alert")).toHaveTextContent("Settings unavailable");
  expect(screen.queryByRole("button", { name: "Review booking change with MFA" })).toBeNull();
});
