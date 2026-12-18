import { render, screen, cleanup } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { it, expect, vi, afterEach } from "vitest";
import Visits from "../Visits";
import { request } from "@/lib/api/client";
vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});
it.each(["customer", "owner", "staff"])(
  "renders %s appointments from the scoped API",
  async (role) => {
    const owner = role === "owner",
      staff = role === "staff";
    request.mockResolvedValue({
      shops: [],
      rows: [
        {
          id: "demo-ref",
          salon: "Studio",
          barber: "Stylist",
          starts: "2030-01-01T00:00:00Z",
          finishes: "2030-01-01T00:30:00Z",
          state: "REQUESTED",
          deadline: "2030-01-01T00:00:00Z",
          treatment: "Trim",
          price: 100,
          token: 500,
        },
      ],
    });
    render(
      <MemoryRouter>
        <Visits owner={owner} staff={staff} />
      </MemoryRouter>,
    );
    expect(await screen.findByText(/Trim/)).toBeInTheDocument();
    expect(request.mock.calls[0][0]).toBe("/visits?owner=" + owner + "&staff=" + staff);
    expect(!!screen.queryByText("Approve")).toBe(owner);
    expect(!!screen.queryByText("Book again")).toBe(!owner && !staff);
  },
);

it("shows walk-in entry for delegated staff", async () => {
  request
    .mockResolvedValueOnce({
      rows: [],
      shops: [],
      queueScope: "worker",
      reception: [{ id: 2, name: "Studio" }],
    })
    .mockResolvedValue([]);
  render(
    <MemoryRouter>
      <Visits staff />
    </MemoryRouter>,
  );
  expect(await screen.findByText(/Register walk-in/)).toBeInTheDocument();
  expect(request).toHaveBeenCalledWith("/visits/walk-menu/2");
  expect(screen.queryByText("Booking rules")).not.toBeInTheDocument();
});
