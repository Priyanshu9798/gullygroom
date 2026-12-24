import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

const mocks = vi.hoisted(() => ({
  mutateAsync: vi.fn(),
}));

vi.mock("@/config/brand", () => ({
  dataMode: "http",
  apiBaseUrl: "http://localhost:9000/api/v1",
}));

vi.mock("@/lib/api/hooks", () => ({
  useStore: () => ({ workspaceStatus: "ready" }),
  useCommand: () => ({ mutateAsync: mocks.mutateAsync, isPending: false }),
}));

import { AuthPage } from "@/features/auth/auth";

function renderVerificationPage(state = null) {
  const entry = { pathname: "/verify-email", state };
  return render(
    <MemoryRouter initialEntries={[entry]}>
      <Routes>
        <Route path="/verify-email" element={<AuthPage mode="verify" />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe("email verification screen", () => {
  beforeEach(() => {
    mocks.mutateAsync.mockReset().mockResolvedValue(null);
  });

  it("uses the registered email when requesting another verification code", async () => {
    renderVerificationPage({ email: "customer@example.com" });

    expect(screen.getByLabelText(/Email address/i)).toHaveValue("customer@example.com");
    fireEvent.click(screen.getByRole("button", { name: /Resend verification/i }));

    await waitFor(() => {
      expect(mocks.mutateAsync).toHaveBeenCalledWith({
        kind: "resendEmail",
        email: "customer@example.com",
      });
    });
  });

  it("does not allow resending while the email address is empty", () => {
    renderVerificationPage();

    const resendButton = screen.getByRole("button", { name: /Resend verification/i });
    expect(resendButton).toBeDisabled();
    fireEvent.click(resendButton);
    expect(mocks.mutateAsync).not.toHaveBeenCalled();
  });
});
