import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render as mount, screen, cleanup, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { it, expect, vi, afterEach } from "vitest";
import Visits from "../Visits";
import { request } from "@/lib/api/client";
vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
function render(children, client = new QueryClient()) {
  return mount(<QueryClientProvider client={client}>{children}</QueryClientProvider>);
}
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

it("limits multiple services to shared staff and requests server slots", async () => {
  const base = {
    shop: 5,
    staff: 7,
    barber: "Ari",
    service: 2,
    treatment: "Trim",
    price: 80,
    duration: 15,
  };
  request
    .mockResolvedValueOnce({
      missing: [],
      offers: [
        base,
        { ...base, service: 3, treatment: "Wash" },
        { ...base, service: 4, staff: 8, treatment: "Colour" },
      ],
    })
    .mockResolvedValueOnce([]);
  render(
    <MemoryRouter initialEntries={["/booking/demo/services?services=3"]}>
      <Visits book />
    </MemoryRouter>,
  );
  expect(await screen.findByRole("checkbox", { name: /Wash/ })).toBeChecked();
  fireEvent.click(screen.getByRole("checkbox", { name: /Trim/ }));
  expect(screen.getByRole("checkbox", { name: /Colour/ })).toBeDisabled();
  fireEvent.change(screen.getByLabelText(/Barber preference/), { target: { value: "staff-7" } });
  fireEvent.change(screen.getByLabelText(/Date in India/), { target: { value: "2030-01-01" } });
  fireEvent.click(screen.getByText("Find times"));
  await waitFor(() => expect(request.mock.calls[1][0]).toBe("/visits/slots"));
  expect(JSON.parse(request.mock.calls[1][1].body).pick).toMatchObject({
    services: [3, 2],
    staff: 7,
    mode: "SPECIFIC",
  });
  expect(await screen.findByText(/No openings/)).toBeVisible();
});

it("refreshes the correct salon checklist after changing approval mode", async () => {
  const client = new QueryClient();
  const key = ["operations", "/visits/readiness/5/details"];
  client.setQueryData(key, { instant: false });
  request.mockImplementation(async (path) =>
    path.startsWith("/visits?")
      ? { shops: [{ id: 5, name: "Studio", instant: false }], rows: [] }
      : [],
  );
  render(
    <MemoryRouter>
      <Visits owner />
    </MemoryRouter>,
    client,
  );
  fireEvent.click(await screen.findByLabelText(/Automatically approve new bookings/));
  await waitFor(() => expect(client.getQueryState(key).isInvalidated).toBe(true));
  expect(request).toHaveBeenCalledWith(
    "/visits/policy/5/true",
    expect.objectContaining({ method: "POST" }),
  );
});

it("guards early walk-in attendance, proposals and processed refunds", async () => {
  const v = {
    id: "testvisit",
    source: "WALK",
    starts: new Date(Date.now() + 86400000).toISOString(),
    finishes: new Date(Date.now() + 90000000).toISOString(),
    price: 100,
    token: 500,
    state: "CONFIRMED",
    treatment: "Test trim",
  };
  request.mockResolvedValue({
    shops: [],
    rows: [v, { ...v, id: "refunded", state: "CANCELLED", paid: true, refund: "PROCESSED" }],
  });
  render(
    <MemoryRouter>
      <Visits owner />
    </MemoryRouter>,
  );
  expect(await screen.findByText(/PROCESSED/)).toBeTruthy();
  for (const text of [/Refund review required/, /Suggest another time/, /^Check in$/])
    expect(screen.queryByText(text)).toBeNull();
});
