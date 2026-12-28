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
    expect((await screen.findAllByText(/Trim/)).length).toBeGreaterThan(0);
    expect(
      screen.getByLabelText("Appointment overview from current results page"),
    ).toBeInTheDocument();
    expect(request.mock.calls[0][0]).toBe("/visits?owner=" + owner + "&staff=" + staff);
    expect(!!screen.queryByText("Approve")).toBe(owner);
    expect(!!screen.queryByText("Book again")).toBe(!owner && !staff);
  },
);

it("keeps owner pending counts scoped to the fetched page when paging", async () => {
  request.mockImplementation(async (url) => ({
    shops: [],
    hasMore: !url.includes("page=1"),
    rows: url.includes("page=1")
      ? []
      : [
          {
            id: "pending-first-page",
            salon: "Studio",
            treatment: "Trim",
            starts: "2030-01-01T09:00:00Z",
            state: "REQUESTED",
          },
        ],
  }));
  render(
    <MemoryRouter>
      <Visits owner />
    </MemoryRouter>,
  );
  expect(await screen.findByText(/1 pending decisions on this results page/)).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Next page" }));
  expect(await screen.findByText(/0 pending decisions on this results page/)).toBeInTheDocument();
  expect(
    screen.getByRole("heading", { name: "Appointments on this results page" }),
  ).toBeInTheDocument();
  expect(request).toHaveBeenCalledWith(expect.stringContaining("page=1"), expect.any(Object));
});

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
  await waitFor(() => expect(request).toHaveBeenCalledWith("/visits/walk-menu/2"));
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
  request.mockImplementation(async (path) =>
    path.startsWith("/visits/options?")
      ? {
          missing: [],
          offers: [
            base,
            { ...base, service: 3, treatment: "Wash" },
            { ...base, service: 4, staff: 8, treatment: "Colour" },
          ],
        }
      : [],
  );
  render(
    <MemoryRouter initialEntries={["/booking/demo/services?services=3"]}>
      <Visits book />
    </MemoryRouter>,
  );
  expect(await screen.findByRole("checkbox", { name: /Wash/ })).toBeChecked();
  fireEvent.click(screen.getByRole("checkbox", { name: /Trim/ }));
  expect(screen.getByRole("checkbox", { name: /Colour/ })).toBeDisabled();
  fireEvent.change(screen.getByLabelText(/Barber preference/), { target: { value: "staff-7" } });
  fireEvent.click(screen.getByRole("button", { name: /Find available times/ }));
  fireEvent.change(screen.getByLabelText(/Date in India/), { target: { value: "2030-01-01" } });
  fireEvent.click(screen.getByText("Find times"));
  await waitFor(() =>
    expect(request.mock.calls.find(([path]) => path === "/visits/slots")).toBeDefined(),
  );
  const slotCall = request.mock.calls.find(([path]) => path === "/visits/slots");
  expect(JSON.parse(slotCall[1].body).pick).toMatchObject({
    services: [3, 2],
    staff: 7,
    mode: "SPECIFIC",
  });
  expect(await screen.findByText(/No openings/)).toBeVisible();
});

it("keeps connected selections while moving back and never fetches slots before requested", async () => {
  request.mockImplementation(async (path) =>
    path.startsWith("/visits/options?")
      ? {
          missing: [],
          unavailable: [],
          offers: [
            {
              shop: 5,
              salon: "Studio",
              staff: 7,
              barber: "Ari",
              service: 2,
              treatment: "Trim",
              price: 80,
              duration: 15,
            },
          ],
        }
      : [],
  );
  render(
    <MemoryRouter initialEntries={["/booking/demo/services?services=2"]}>
      <Visits book />
    </MemoryRouter>,
  );
  expect(await screen.findByRole("checkbox", { name: /Trim/ })).toBeChecked();
  expect(screen.getByRole("button", { name: /Services/ })).toHaveAttribute("aria-current", "step");
  expect(request.mock.calls.some(([path]) => path === "/visits/slots")).toBe(false);
  fireEvent.click(screen.getByRole("button", { name: /Find available times/ }));
  expect(screen.getByRole("button", { name: /Date & time/ })).toHaveAttribute(
    "aria-current",
    "step",
  );
  fireEvent.click(screen.getByRole("button", { name: /Back to services/ }));
  expect(screen.getByRole("checkbox", { name: /Trim/ })).toBeChecked();
});

it("recovers a direct review URL to services when no server quote exists", async () => {
  request.mockResolvedValue({
    missing: [],
    unavailable: [],
    offers: [
      {
        shop: 5,
        salon: "Studio",
        staff: 7,
        barber: "Ari",
        service: 2,
        treatment: "Trim",
        price: 80,
        duration: 15,
      },
    ],
  });
  render(
    <MemoryRouter initialEntries={["/booking/demo/review?services=2"]}>
      <Visits book />
    </MemoryRouter>,
  );
  expect(await screen.findByRole("checkbox", { name: /Trim/ })).toBeChecked();
  expect(screen.getByRole("button", { name: /Services/ })).toHaveAttribute("aria-current", "step");
  expect(screen.queryByRole("button", { name: /Request appointment/ })).toBeNull();
});

it("shows the authoritative quote only after selecting a returned slot", async () => {
  const offer = {
    shop: 5,
    salon: "Studio",
    staff: 7,
    barber: "Ari",
    service: 2,
    treatment: "Trim",
    price: 80,
    duration: 15,
    instant: false,
  };
  request.mockImplementation(async (path) => {
    if (path.startsWith("/visits/options?"))
      return { missing: [], unavailable: [], offers: [offer] };
    if (path === "/visits/slots")
      return [
        {
          pick: { shop: 5, staff: 7, services: [2], start: "2030-01-01T09:00:00Z" },
          price: 80,
          token: 1000,
          barber: "Ari",
          seat: 1,
          completion: "2030-01-01T09:15:00Z",
          release: "2030-01-01T09:20:00Z",
          pricing: {
            serviceAmountPaise: 8000,
            customerFeePaise: 0,
            commissionPaise: 1000,
            platformChargePaise: 1000,
            customerTotalPaise: 8000,
            paymentMode: "SPLIT",
            salonAmountPaise: 7000,
          },
        },
      ];
    return [];
  });
  render(
    <MemoryRouter initialEntries={["/booking/demo/services?services=2"]}>
      <Visits book />
    </MemoryRouter>,
  );
  await screen.findByRole("checkbox", { name: /Trim/ });
  expect(screen.getByText("Awaiting server quote")).toBeVisible();
  fireEvent.click(screen.getByRole("button", { name: /Find available times/ }));
  fireEvent.change(screen.getByLabelText(/Date in India/), { target: { value: "2030-01-01" } });
  fireEvent.click(screen.getByRole("button", { name: "Find times" }));
  fireEvent.click(await screen.findByRole("button", { name: /Ari.*₹80/ }));
  expect(screen.getByRole("button", { name: /Review/ })).toHaveAttribute("aria-current", "step");
  expect(screen.getByText(/Server quote: ₹80.00/)).toBeVisible();
  expect(screen.getByRole("button", { name: "Request appointment" })).toBeEnabled();
  expect(request.mock.calls.some(([path]) => path === "/visits")).toBe(false);
});

it("aborts an in-flight slot request when the selected date changes", async () => {
  let finishSlots;
  request.mockImplementation((path) => {
    if (path.startsWith("/visits/options?"))
      return Promise.resolve({
        missing: [],
        unavailable: [],
        offers: [
          {
            shop: 5,
            salon: "Studio",
            staff: 7,
            barber: "Ari",
            service: 2,
            treatment: "Trim",
            price: 80,
            duration: 15,
          },
        ],
      });
    if (path === "/visits/slots")
      return new Promise((resolve) => {
        finishSlots = resolve;
      });
    return Promise.resolve([]);
  });
  render(
    <MemoryRouter initialEntries={["/booking/demo/services?services=2"]}>
      <Visits book />
    </MemoryRouter>,
  );
  await screen.findByRole("checkbox", { name: /Trim/ });
  fireEvent.click(screen.getByRole("button", { name: /Find available times/ }));
  fireEvent.change(screen.getByLabelText(/Date in India/), { target: { value: "2030-01-01" } });
  fireEvent.click(screen.getByRole("button", { name: "Find times" }));
  const slotCall = request.mock.calls.find(([path]) => path === "/visits/slots");
  expect(slotCall[1].signal.aborted).toBe(false);
  fireEvent.click(document.querySelectorAll(".booking-date-strip button")[1]);
  expect(slotCall[1].signal.aborted).toBe(true);
  finishSlots([{ pick: { start: "2030-01-01T09:00:00Z" }, barber: "Ari", price: 80 }]);
  await waitFor(() => expect(screen.queryByRole("button", { name: /Ari.*₹80/ })).toBeNull());
});

it("distinguishes requested, payment-due, confirmed and terminal customer states", async () => {
  const states = ["REQUESTED", "PAY", "CONFIRMED", "EXPIRED", "DECLINED", "CANCELLED"];
  request.mockResolvedValue({
    rows: states.map((state, index) => ({
      id: `visit-${index}`,
      state,
      salon: "Studio",
      treatment: "Trim",
      barber: "Ari",
      seat: 1,
      starts: "2030-01-01T09:00:00Z",
      finishes: "2030-01-01T09:15:00Z",
      deadline: "2030-01-01T08:50:00Z",
      price: 80,
      token: 1000,
    })),
  });
  render(
    <MemoryRouter>
      <Visits />
    </MemoryRouter>,
  );
  for (const heading of [
    "Appointment request submitted",
    "Complete your payment",
    "Appointment confirmed",
    "Appointment hold expired",
    "Appointment request declined",
    "Appointment cancelled",
  ])
    expect(await screen.findByText(heading)).toBeVisible();
});

it("does not treat an uncertain checkout callback as confirmed or retry payment automatically", async () => {
  const visit = {
    id: "pending-visit",
    state: "PAY",
    salon: "Studio",
    treatment: "Trim",
    barber: "Ari",
    seat: 1,
    source: "ONLINE",
    starts: "2030-01-01T09:00:00Z",
    finishes: "2030-01-01T09:15:00Z",
    deadline: "2030-01-01T08:50:00Z",
    price: 80,
    token: 1000,
  };
  request.mockImplementation(async (path) => {
    if (path === "/visits/pending-visit/order")
      return { key: "test-key", order_id: "order_test", amount: 1000, currency: "INR" };
    if (path === "/visits/pending-visit/verify") return { received: false };
    return { rows: [visit] };
  });
  window.Razorpay = class {
    constructor(options) {
      this.options = options;
    }
    open() {
      this.options.handler({
        razorpay_order_id: "order_test",
        razorpay_payment_id: "pay_test",
        razorpay_signature: "synthetic",
      });
    }
  };
  try {
    render(
      <MemoryRouter>
        <Visits />
      </MemoryRouter>,
    );
    fireEvent.click(await screen.findByRole("button", { name: /Pay ₹10/ }));
    expect(await screen.findByRole("alert")).toHaveTextContent(/Capture pending/);
    expect(screen.getByText("Complete your payment")).toBeVisible();
    expect(screen.queryByText("Appointment confirmed")).toBeNull();
    expect(
      request.mock.calls.filter(([path]) => path === "/visits/pending-visit/order"),
    ).toHaveLength(1);
    expect(
      request.mock.calls.filter(([path]) => path === "/visits/pending-visit/verify"),
    ).toHaveLength(1);
  } finally {
    delete window.Razorpay;
  }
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

it.each([
  [["Salon temporarily unavailable."], false, "Online booking unavailable for this salon"],
  [["No active chair available."], false, "Salon not ready for online booking"],
  [[], true, "Automatic approval"],
  [[], false, "Manual approval by salon"],
])("uses server availability and approval %j %s", async (missing, instant, expected) => {
  request.mockResolvedValue({
    missing,
    offers: missing.length
      ? []
      : [
          {
            instant,
            shop: 1,
            staff: 1,
            service: 3,
            price: 150,
            duration: 30,
            barber: "Barber",
            treatment: "Haircut",
          },
        ],
  });
  render(
    <MemoryRouter>
      <Visits book />
    </MemoryRouter>,
  );
  expect(await screen.findByText(expected)).toBeVisible();
});
it.each(["QUEUED", "PENDING", "PROCESSED", "FAILED", "REVIEW_REQUIRED", null])(
  "shows one refund status for %s",
  async (refund) => {
    request.mockResolvedValue({
      rows: [
        {
          id: "example-ref",
          state: "CANCELLED",
          paid: true,
          refund,
          price: 50,
          token: 500,
          starts: "2027-01-01T12:00Z",
          finishes: "2027-01-01T12:30Z",
        },
      ],
    });
    render(
      <MemoryRouter>
        <Visits />
      </MemoryRouter>,
    );
    const status = await screen.findAllByText(/Refund/);
    expect(status).toHaveLength(1);
    expect(status[0]).toHaveTextContent(refund ? refund.replaceAll("_", " ") : "review required");
  },
);

it.each([
  [-1800001, false, false],
  [-1800000, true, false],
  [599999, true, false],
  [600000, true, true],
])("respects attendance boundaries at %i milliseconds", async (delta, canCheck, canMark) => {
  const now = Date.parse("2030-01-01T09:00:00Z");
  const clock = vi.spyOn(Date, "now").mockReturnValue(now);
  try {
    request.mockResolvedValue({
      shops: [],
      rows: [
        {
          id: "test-visit",
          state: "CONFIRMED",
          starts: new Date(now - delta).toISOString(),
          finishes: new Date(now + 3600000).toISOString(),
          grace_minutes: 10,
          treatment: "Fixture cut",
          price: 100,
          token: 500,
          source: "ONLINE",
          grouped: true,
        },
      ],
    });
    render(
      <MemoryRouter>
        <Visits owner />
      </MemoryRouter>,
    );
    await screen.findAllByText(/Fixture cut/);
    expect(!!screen.queryByText("Check in")).toBe(canCheck);
    expect(!!screen.queryByText("No show")).toBe(canMark);
    expect(screen.queryByText("Suggest another time")).toBeNull();
  } finally {
    clock.mockRestore();
  }
});

it.each([
  [7, "3,2", true],
  [8, "3,2", false],
  [7, "3,9", false],
])("revalidates repeat barber %i and services %s", async (staff, services, valid) => {
  request.mockResolvedValue({
    missing: [],
    offers: [2, 3].map((service) => ({
      shop: 5,
      service,
      staff: 7,
      barber: "Ari",
      treatment: "Cut " + service,
      price: 80,
      duration: 15,
    })),
  });
  render(
    <MemoryRouter
      initialEntries={["/booking/demo/services?repeat=1&staff=" + staff + "&services=" + services]}
    >
      <Visits book />
    </MemoryRouter>,
  );
  const barber = await screen.findByLabelText(/Barber preference/);
  expect(barber.value).toBe(valid ? "staff-7" : "");
  const continueButton = screen.getByRole("button", { name: /Find available times/ });
  expect(continueButton).toBeDisabled();
  if (valid) {
    fireEvent.click(screen.getByLabelText(/confirm this new/));
    expect(continueButton).toBeEnabled();
    fireEvent.click(continueButton);
  } else {
    expect(screen.queryByLabelText(/Date in India/)).toBeNull();
    expect(request.mock.calls.filter(([path]) => !path.endsWith("/offers"))).toHaveLength(1);
    return;
  }
  const date = screen.getByLabelText(/Date in India/);
  expect(date.value).toBe("");
  fireEvent.change(date, { target: { value: "2030-01-01" } });
  const find = screen.getByText("Find times");
  expect(find).toBeEnabled();
  expect(request.mock.calls.filter(([path]) => !path.endsWith("/offers"))).toHaveLength(1);
});
