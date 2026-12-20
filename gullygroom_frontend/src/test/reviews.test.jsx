import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react";
import { it, expect, vi, afterEach } from "vitest";
import { VisitReview, PublishedReviews } from "../VisitReview";
import { request } from "@/lib/api/client";
vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});
function mount(component) {
  render(<QueryClientProvider client={new QueryClient()}>{component}</QueryClientProvider>);
}
it("keeps both review forms closed until both parties confirm", async () => {
  const status = {
    available: true,
    open: true,
    customer: true,
    received: false,
    performed: false,
    reviews: [],
  };
  request
    .mockResolvedValueOnce(status)
    .mockResolvedValueOnce(null)
    .mockResolvedValue({ ...status, received: true });
  mount(<VisitReview scope="buyer" visit="appointment" />);
  fireEvent.click(screen.getByText(/Service confirmation/));
  fireEvent.click(await screen.findByText(/personally received/));
  expect(await screen.findByText(/Waiting for the other/)).toBeInTheDocument();
  expect(screen.queryByLabelText(/stars/)).toBeNull();
  expect(request).toHaveBeenCalledWith(
    "/reviews/visits/appointment/confirm/RECEIVED",
    expect.objectContaining({ method: "PUT" }),
  );
});
it("accepts a barber rating without salon stars and counts code points", async () => {
  request.mockResolvedValue({
    available: true,
    open: true,
    customer: true,
    received: true,
    performed: true,
    reviews: [],
  });
  mount(<VisitReview scope="buyer" visit="v" />);
  fireEvent.click(screen.getByText(/Service confirmation/));
  fireEvent.change(await screen.findByLabelText("Barber stars"), { target: { value: "4" } });
  const field = screen.getByLabelText(/Barber comments/);
  const button = screen.getByText("Publish barber rating");
  const symbol = String.fromCodePoint(0x1f600);
  fireEvent.change(field, { target: { value: symbol.repeat(501) } });
  expect(button).toBeDisabled();
  fireEvent.change(field, { target: { value: symbol.repeat(500) } });
  fireEvent.click(button);
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/reviews/visits/v/BARBER",
      expect.objectContaining({ method: "POST" }),
    ),
  );
});
it("renders public text literally", async () => {
  request.mockResolvedValue({
    summary: { count: 1, average: 4 },
    rows: [{ id: "r", rating: 4, reviewer: "First L.", body: "<b>literal</b>" }],
  });
  mount(<PublishedReviews slug="demo" />);
  expect(await screen.findByText("<b>literal</b>")).toBeInTheDocument();
});
