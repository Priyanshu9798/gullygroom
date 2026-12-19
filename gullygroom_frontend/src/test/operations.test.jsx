import { MemoryRouter } from "react-router-dom";
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, it, expect, vi } from "vitest";
import { instant } from "@/features/operations/api";
import { Schedule } from "@/features/operations/schedule";
import { Resources, Assignments } from "@/features/operations/resources";
import { Directory } from "@/features/operations/directory";
import { request } from "@/lib/api/client";
vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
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
  request.mockResolvedValue(week);
  show(<Schedule path="/owner/shops/1/staff/9/schedule" />);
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
  fireEvent.click(screen.getByText("Assigned"));
  fireEvent.click(screen.getByText("Save"));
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
  expect(await screen.findByText(/Haircut/)).toBeVisible();
  expect(await screen.findByText(/No operational chairs/)).toBeVisible();
  expect(screen.getByRole("link", { name: "Choose this service" })).toHaveAttribute(
    "href",
    "/booking/studio/services?services=3",
  );
  expect(request.mock.calls.every(([, opts]) => opts.skipAuth)).toBe(true);
});
