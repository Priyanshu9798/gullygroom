import { describe, expect, it, vi, beforeEach } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import SecuritySettings from "@/features/workspace/SecuritySettings";
import { request, setAccessToken } from "@/lib/api/client";
import QRCode from "qrcode";

vi.mock("@/lib/api/client", () => ({ request: vi.fn(), setAccessToken: vi.fn() }));
vi.mock("qrcode", () => ({ default: { toDataURL: vi.fn() } }));

const profile = { fullName: "Synthetic Admin", email: "admin@example.org", role: "ADMIN" };
const sessions = [{ id: "s1", deviceLabel: "Browser" }];

beforeEach(() => {
  request.mockReset();
  setAccessToken.mockReset();
  QRCode.toDataURL.mockReset().mockResolvedValue("data:image/png;base64,synthetic");
  request.mockImplementation(
    (path) =>
      ({
        "/users/me": profile,
        "/admin/mfa/status": { enrolled: true, remainingRecoveryCodes: 2 },
        "/users/me/sessions": sessions,
      })[path] || {},
  );
});

describe("SecuritySettings", () => {
  it("loads the protected administrator security view", async () => {
    render(<SecuritySettings />);
    expect(await screen.findByText(/Synthetic Admin/)).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Replace authenticator" })).toBeInTheDocument();
  });

  it("starts and confirms a replacement, then displays recovery codes", async () => {
    request.mockImplementation(async (path, _options) => {
      if (path === "/users/me") return profile;
      if (path === "/admin/mfa/status") return { enrolled: true, remainingRecoveryCodes: 2 };
      if (path === "/users/me/sessions") return sessions;
      if (path.endsWith("/replacement/start"))
        return { challengeId: "c1", otpauthUri: "otpauth://test", secret: "TESTSETUPKEY" };
      if (path.endsWith("/replacement/confirm"))
        return { token: { accessToken: "replacement-session" }, recoveryCodes: ["NEW-1"] };
      return {};
    });
    render(<SecuritySettings />);
    await screen.findByText(/Synthetic Admin/);
    fireEvent.change(screen.getByLabelText("Current password"), { target: { value: "secret" } });
    fireEvent.click(screen.getByRole("button", { name: "Start replacement" }));
    expect(
      await screen.findByRole("img", { name: "Scan the new authenticator QR code" }),
    ).toHaveAttribute("src", "data:image/png;base64,synthetic");
    expect(QRCode.toDataURL).toHaveBeenCalledWith("otpauth://test", { width: 200, margin: 1 });
    expect(screen.getByText("TESTSETUPKEY")).toBeInTheDocument();
    expect(screen.queryByText(/otpauth:\/\/test/)).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("New TOTP"), { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: "Confirm replacement" }));
    expect(await screen.findByText("NEW-1")).toBeInTheDocument();
    expect(setAccessToken).toHaveBeenCalledWith("replacement-session");
    expect(screen.queryByLabelText("Current password")).not.toBeInTheDocument();
  });

  it("cancels a challenge and prevents duplicate submission while busy", async () => {
    let resolve;
    request.mockImplementation((path) => {
      if (path === "/users/me") return profile;
      if (path === "/admin/mfa/status") return { enrolled: true, remainingRecoveryCodes: 2 };
      if (path === "/users/me/sessions") return sessions;
      if (path.endsWith("/replacement/start"))
        return new Promise((r) => {
          resolve = r;
        });
      return {};
    });
    render(<SecuritySettings />);
    await screen.findByText(/Synthetic Admin/);
    fireEvent.change(screen.getByLabelText("Current password"), { target: { value: "secret" } });
    fireEvent.click(screen.getByRole("button", { name: "Start replacement" }));
    expect(screen.getByRole("button", { name: "Start replacement" })).toBeDisabled();
    resolve({ challengeId: "c1", otpauthUri: "uri" });
    await waitFor(() => expect(screen.getByRole("button", { name: "Cancel" })).toBeInTheDocument());
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Replace authenticator" })).toBeInTheDocument(),
    );
  });

  it("revokes an individual session and signs out all sessions", async () => {
    render(<SecuritySettings />);
    await screen.findByText(/Browser/);
    fireEvent.click(screen.getByRole("button", { name: "Revoke" }));
    await waitFor(() =>
      expect(request).toHaveBeenCalledWith(
        "/users/me/sessions/s1",
        expect.objectContaining({ method: "DELETE" }),
      ),
    );
    fireEvent.click(screen.getByRole("button", { name: "Sign out all devices" }));
    expect(request).toHaveBeenCalledWith(
      "/auth/logout-all",
      expect.objectContaining({ method: "POST" }),
    );
  });
});
