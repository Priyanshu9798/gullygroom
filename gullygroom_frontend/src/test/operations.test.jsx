import Visits from "@/Visits";
import { MemoryRouter } from "react-router-dom";
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, it, expect, vi } from "vitest";
import { instant } from "@/features/operations/api";
import { Schedule } from "@/features/operations/schedule";
import { Resources, Assignments } from "@/features/operations/resources";
import { Directory } from "@/features/operations/directory";
import { request } from "@/lib/api/client";
vi.mock("@/lib/api/client", () => ({
  request: vi.fn(),
  subscribe: () => () => {},
  snapshot: () => null,
}));
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});
function show(el) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={client}>{el}</QueryClientProvider>);
}
it("uses salon time and rejects a nonexistent local time", () => {
  expect(instant("2038-01-04T10:30", "Asia/Kolkata")).toBe("2038-01-04T05:00:00.000Z");
  expect(() => instant("2026-03-08T02:30", "America/New_York")).toThrow();
});
it("blocks duplicate shifts, resets and saves the current schedule revision", async () => {
  const week = {
    version: 8,
    windows: [{ kind: "SHIFT", starts: "09:00:00", ends: "18:00:00", weekday: 1, workDate: null }],
  };
  request.mockImplementation(async (path) => (path.endsWith("/business-hours") ? [] : week));
  show(<Schedule root="/owner/shops/1" path="/owner/shops/1/staff/9/schedule" />);
  fireEvent.click(await screen.findByText("Add shift"));
  expect(screen.getByRole("alert")).toHaveTextContent("overlap");
  expect(screen.getByText("Save schedule")).toBeDisabled();
  fireEvent.click(screen.getByText("Reset changes"));
  fireEvent.click(screen.getByText("Add break"));
  fireEvent.click(screen.getByText("Save schedule"));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/owner/shops/1/staff/9/schedule",
      expect.objectContaining({ method: "PUT" }),
    ),
  );
  const write = request.mock.calls.find(([, o]) => o.method === "PUT");
  expect(JSON.parse(write[1].body)).toMatchObject({
    version: 8,
    windows: [{ kind: "SHIFT" }, { kind: "BREAK" }],
  });
});
it("submits null inheritance without converting an explicit zero price to null", async () => {
  request.mockResolvedValue(null);
  show(
    <Assignments
      root="/owner/shops/3"
      staff={8}
      services={[{ id: 4, name: "Cut", price: 90, duration: 30 }]}
      links={[]}
    />,
  );
  fireEvent.change(screen.getByLabelText(/Custom price/), { target: { value: "0" } });
  expect(screen.getByLabelText("Offer this service")).toBeRequired();
  fireEvent.change(screen.getByLabelText("Offer this service"), { target: { value: "yes" } });
  fireEvent.click(screen.getByText("Save assignment"));
  await waitFor(() => expect(request).toHaveBeenCalledTimes(1));
  expect(request.mock.calls[0][0]).toBe("/owner/shops/3/staff/8/services/4");
  expect(JSON.parse(request.mock.calls[0][1].body)).toMatchObject({
    customPrice: "0",
    customDuration: null,
    active: true,
  });
});
it("does not duplicate a pending staff submission", async () => {
  request.mockImplementation(() => new Promise(() => {}));
  show(<Resources kind="staff" root="/owner/shops/4" rows={[]} />);
  fireEvent.click(screen.getByText("I also provide services"));
  fireEvent.change(screen.getByLabelText("Display name"), { target: { value: "Stylist" } });
  const form = screen.getByText("Save").closest("form");
  fireEvent.submit(form);
  fireEvent.submit(form);
  await waitFor(() => expect(request).toHaveBeenCalledTimes(1));
  expect(request.mock.calls[0][0]).toBe("/owner/shops/4/staff");
  expect(JSON.parse(request.mock.calls[0][1].body).self).toBe(true);
});
it("loads the public directory and links the chosen service to booking", async () => {
  request.mockImplementation(async (path) =>
    path.endsWith("/services") ? [{ id: 3, name: "Haircut", price: 150, duration: 30 }] : [],
  );
  show(
    <MemoryRouter>
      <Directory slug="studio" />
    </MemoryRouter>,
  );
  expect(await screen.findByRole("link", { name: "Choose Haircut" })).toBeVisible();
  expect(await screen.findByText(/No operational chairs/)).toBeVisible();
  expect(screen.getByRole("link", { name: "Choose Haircut" })).toHaveAttribute(
    "href",
    "/booking/studio/services?services=3",
  );
  expect(request.mock.calls.every(([, opts]) => opts.skipAuth)).toBe(true);
  expect(await screen.findByRole("status")).toHaveTextContent(
    "No team members with bookable services and shifts are listed by this salon yet.",
  );
});

it("shows a listed salon team member when the public staff resource returns one", async () => {
  request.mockImplementation(async (path) =>
    path.endsWith("/staff")
      ? [
          {
            id: 5,
            display_name: "Asha Mehta",
            votes: 0,
            services: [{ serviceId: 3, name: "Haircut", terms: { price: 150, duration: 30 } }],
          },
        ]
      : [],
  );
  show(
    <MemoryRouter>
      <Directory slug="studio" />
    </MemoryRouter>,
  );
  expect(await screen.findByText("Asha Mehta")).toBeVisible();
  expect(screen.getByText(/Haircut.*₹150\.00.*30 min/)).toBeVisible();
  expect(screen.queryByText(/No team members with bookable services/)).not.toBeInTheDocument();
});

it("explains unavailable services and keeps eligible services selectable", async () => {
  request.mockImplementation(async (path) =>
    path.endsWith("/services")
      ? [
          {
            id: 3,
            name: "Cut",
            price: 100,
            duration: 20,
            unavailableReason: "No eligible barber.",
          },
          { id: 4, name: "Trim", price: 50, duration: 10 },
        ]
      : [],
  );
  show(
    <MemoryRouter>
      <Directory slug="studio" />
    </MemoryRouter>,
  );
  expect(await screen.findByText(/Unavailable · No eligible barber/)).toBeVisible();
  expect(screen.getByRole("link", { name: "Choose Trim" })).toHaveAttribute(
    "href",
    "/booking/studio/services?services=4",
  );
});

it("previews split business hours without writing, preserving date overrides", async () => {
  const override = {
    weekday: 2,
    kind: "OFF",
    workDate: "2038-01-05",
    starts: "00:00",
    ends: "23:59",
  };
  request.mockImplementation(async (path) =>
    path.endsWith("/business-hours")
      ? [
          {
            dayOfWeek: 1,
            closed: false,
            intervals: [
              { startTime: "09:00", endTime: "12:00" },
              { startTime: "13:00", endTime: "17:00" },
            ],
          },
          { dayOfWeek: 2, closed: true, intervals: [] },
        ]
      : { version: 2, windows: [override] },
  );
  show(<Schedule root="/owner/shops/1" path="/owner/shops/1/staff/9/schedule" />);
  fireEvent.click(await screen.findByText("Copy salon business hours"));
  expect(request.mock.calls.some(([, o]) => o.method === "PUT")).toBe(false);
  fireEvent.click(screen.getByText("Save schedule"));
  await waitFor(() => expect(request.mock.calls.some(([, o]) => o.method === "PUT")).toBe(true));
  const write = request.mock.calls.find(([, o]) => o.method === "PUT");
  expect(JSON.parse(write[1].body)).toMatchObject({
    version: 2,
    windows: [
      override,
      { weekday: 1, kind: "SHIFT", starts: "09:00" },
      { weekday: 1, kind: "SHIFT", starts: "13:00" },
    ],
  });
});

it.each([
  [401, "Sign in with a customer account"],
  [403, "Sign in with a customer account"],
  [503, "Booking server unavailable"],
])("distinguishes booking HTTP failure %i", async (status, message) => {
  request.mockRejectedValue({ status });
  show(
    <MemoryRouter>
      <Visits book />
    </MemoryRouter>,
  );
  expect(screen.getByText("Loading…")).toBeVisible();
  expect(await screen.findByRole("alert")).toHaveTextContent(message);
  expect(screen.queryByText("Find times")).not.toBeInTheDocument();
});

it("shows a successful empty options response separately from an API error", async () => {
  request.mockResolvedValue({ offers: [], missing: [], unavailable: [] });
  show(
    <MemoryRouter>
      <Visits book />
    </MemoryRouter>,
  );
  expect(await screen.findByText(/No services returned/)).toBeVisible();
  expect(screen.queryByRole("alert")).not.toBeInTheDocument();
});
