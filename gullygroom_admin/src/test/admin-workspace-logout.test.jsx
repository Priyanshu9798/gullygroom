import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

const mocks = vi.hoisted(() => ({ mutateAsync: vi.fn() }));
vi.mock("@/config/brand", () => ({ dataMode: "http" }));
vi.mock("@/lib/api/hooks", () => ({
  useStore: () => ({ users: [], shops: [], bookings: [], blocks: [], notices: [] }),
  useCommand: () => ({ mutateAsync: mocks.mutateAsync, isPending: false }),
}));
vi.mock("@/lib/favourites", () => ({ useFavorites: () => ({ favorites: [] }) }));
vi.mock("@/mocks/engine", () => ({ currentUser: () => ({ id: 6, role: "ADMIN" }) }));

import { Workspace } from "@/features/workspace/layout";

describe("Admin workspace logout", () => {
  beforeEach(() => mocks.mutateAsync.mockReset().mockResolvedValue(null));

  it("exposes accessible controls in desktop and mobile navigation and redirects after revocation", async () => {
    render(
      <MemoryRouter initialEntries={["/admin/dashboard"]}>
        <Routes>
          <Route path="/admin/dashboard" element={<Workspace>Dashboard</Workspace>} />
          <Route path="/login" element={<p>Admin login page</p>} />
        </Routes>
      </MemoryRouter>,
    );
    const controls = screen.getAllByRole("button", { name: "Sign out" });
    expect(controls).toHaveLength(2);
    expect(controls[0].closest(".workspace-desktop-links")).not.toBeNull();
    expect(controls[1].closest(".workspace-mobile-menu")).not.toBeNull();
    fireEvent.click(controls[0]);
    await waitFor(() => expect(mocks.mutateAsync).toHaveBeenCalledWith({ kind: "logout" }));
    expect(await screen.findByText("Admin login page")).toBeInTheDocument();
  });

  it("keeps the protected workspace visible if server revocation fails", async () => {
    mocks.mutateAsync.mockRejectedValueOnce(new Error("unavailable"));
    render(
      <MemoryRouter initialEntries={["/admin/dashboard"]}>
        <Routes>
          <Route path="/admin/dashboard" element={<Workspace>Dashboard</Workspace>} />
          <Route path="/login" element={<p>Admin login page</p>} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.click(screen.getAllByRole("button", { name: "Sign out" })[0]);
    await waitFor(() => expect(mocks.mutateAsync).toHaveBeenCalledOnce());
    expect(screen.queryByText("Admin login page")).not.toBeInTheDocument();
  });
});
