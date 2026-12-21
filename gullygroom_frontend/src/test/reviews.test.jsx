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
it("uses server deadlines and requires confirmation to erase a rating", async () => {
  const status = {
    available: true,
    open: true,
    customer: true,
    received: true,
    performed: true,
    submit_until: Date.UTC(2030, 1, 10, 10),
    reviews: [
      {
        subject: "SALON",
        id: "s",
        visibility: "PUBLISHED",
        revision: 3,
        rating: 4,
        editable: true,
        edit_until: Date.UTC(2030, 1, 3, 10),
      },
    ],
  };
  request.mockResolvedValue(status);
  mount(<VisitReview scope="a" visit="v" />);
  fireEvent.click(screen.getByText("Service confirmation and ratings"));
  expect(await screen.findByText(/Publish before/)).toHaveTextContent(/IST/);
  expect(screen.getByText(/Edit before/)).toHaveTextContent(/IST/);
  fireEvent.click(screen.getByText("Delete salon rating"));
  expect(request).toHaveBeenCalledTimes(1);
  fireEvent.click(screen.getByText("Confirm deletion"));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/reviews/s?revision=3",
      expect.objectContaining({ method: "DELETE" }),
    ),
  );
});
it("shows a failed submission without clearing the customer message", async () => {
  request
    .mockResolvedValueOnce({
      available: true,
      open: true,
      customer: true,
      received: true,
      performed: true,
      reviews: [],
    })
    .mockRejectedValueOnce({ status: 409 });
  mount(<VisitReview scope="a" visit="v" />);
  fireEvent.click(screen.getByText("Service confirmation and ratings"));
  fireEvent.change(await screen.findByLabelText("Salon stars"), { target: { value: "3" } });
  const field = screen.getByLabelText(/Salon comments/);
  fireEvent.change(field, { target: { value: "A visit" } });
  fireEvent.click(screen.getByText("Publish salon rating"));
  expect(await screen.findByRole("alert")).toHaveTextContent("Could not save");
  expect(field).toHaveValue("A visit");
});
it("shows one appeal instead of offering republication after moderation", async () => {
  request.mockResolvedValue({
    available: true,
    open: false,
    customer: true,
    reviews: [{ subject: "BARBER", id: "r", visibility: "HIDDEN", revision: 5, rating: 3 }],
  });
  mount(<VisitReview scope="a" visit="v" />);
  fireEvent.click(screen.getByText("Service confirmation and ratings"));
  expect(await screen.findByText("HIDDEN")).toBeVisible();
  expect(screen.queryByLabelText("Barber stars")).toBeNull();
  fireEvent.change(screen.getByLabelText(/Explain your appeal/), {
    target: { value: "Please review" },
  });
  fireEvent.click(screen.getByText("Submit appeal"));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/reviews/r/appeal",
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({ text: "Please review", revision: 5 }),
      }),
    ),
  );
});
it("paginates published reviews and shows an unrated result distinctly", async () => {
  request
    .mockResolvedValueOnce({
      summary: { count: 21, average: 5 },
      distribution: [{ rating: 5, votes: 21 }],
      rows: [
        {
          id: "r",
          rating: 5,
          reviewer: "First L.",
          body: "Review",
          edited: true,
          reply: "Thank you",
        },
      ],
      more: true,
    })
    .mockResolvedValueOnce({ summary: { count: 0, average: null }, rows: [] });
  mount(<PublishedReviews slug="demo" />);
  expect(await screen.findByText(/5 stars - 21/)).toBeVisible();
  expect(screen.getByText(/edited/)).toBeVisible();
  expect(screen.getByText(/Thank you/)).toBeVisible();
  fireEvent.click(screen.getByText("More reviews"));
  expect(await screen.findByText("No verified reviews yet.")).toBeVisible();
  expect(request.mock.calls[1][0]).toContain("page=1");
});
