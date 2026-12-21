import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen, fireEvent, waitFor } from "@testing-library/react";
import { it, expect, vi, afterEach } from "vitest";
import Reputation from "../Reputation";
import { ReviewList } from "../ReviewDiscussion";
import { request } from "@/lib/api/client";
vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});
function mount(component) {
  render(<QueryClientProvider client={new QueryClient()}>{component}</QueryClientProvider>);
}
const report = {
  period: { votes: 0, awaiting: 0 },
  lifetime: { votes: 2, average: 4 },
  distribution: [],
  trend: [],
  barbers: [],
  retention: [],
};
it("shows owner suppression and avoids requesting an oversized period", async () => {
  request.mockResolvedValue(report);
  mount(<Reputation shop={{ id: 3, name: "Studio" }} />);
  fireEvent.click(screen.getByText("Studio reputation"));
  expect(await screen.findByText(/Not enough verified/)).toBeVisible();
  expect(request.mock.calls[0][0]).toBe("/reputation?days=30&shop=3");
  fireEvent.change(screen.getByLabelText("Period"), { target: { value: "custom" } });
  fireEvent.change(screen.getByLabelText("From"), { target: { value: "2020-01-01" } });
  fireEvent.change(screen.getByLabelText("Through"), { target: { value: "2021-01-01" } });
  expect(screen.getByText(/Choose a period/)).toBeVisible();
  expect(request).toHaveBeenCalledTimes(1);
});
it("never sends a barber identity override and handles unavailable analytics", async () => {
  request
    .mockRejectedValueOnce({ status: 403 })
    .mockResolvedValueOnce({ ...report, recent: [{ rating: 4, body: "Good" }] });
  mount(<Reputation />);
  fireEvent.click(screen.getByText("My barber reputation"));
  fireEvent.click(await screen.findByText("Retry ratings"));
  expect(await screen.findByText(/Good/)).toBeVisible();
  expect(request.mock.calls[0][0]).toBe("/reputation?days=30");
});
it("requires a reason and sends the displayed revision for moderation", async () => {
  request.mockResolvedValue([
    { id: "r", revision: 5, subject: "SALON", visibility: "PUBLISHED", rating: 3, reports: "SPAM" },
  ]);
  const client = new QueryClient();
  const key = ["operations", "/shops/studio/staff"];
  client.setQueryData(key, []);
  render(
    <QueryClientProvider client={client}>
      <ReviewList />
    </QueryClientProvider>,
  );
  const hide = await screen.findByText("HIDE");
  expect(hide).toBeDisabled();
  fireEvent.change(screen.getByLabelText("Decision reason"), { target: { value: "SPAM" } });
  fireEvent.click(hide);
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/reviews/r/decision",
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({ action: "HIDE", reason: "SPAM", revision: 5 }),
      }),
    ),
  );
  await waitFor(() => expect(client.getQueryState(key).isInvalidated).toBe(true));
});
it("allows the owner to update an existing reply with optimistic locking", async () => {
  request.mockResolvedValue([
    { id: "r", revision: 3, subject: "SALON", visibility: "PUBLISHED", reply: "Old", rating: 5 },
  ]);
  mount(<ReviewList shop={42} />);
  const input = await screen.findByLabelText("Salon reply");
  expect(input).toHaveValue("Old");
  fireEvent.change(input, { target: { value: "New" } });
  fireEvent.click(screen.getByText("Save reply"));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/reviews/r/reply",
      expect.objectContaining({
        method: "PUT",
        body: JSON.stringify({ text: "New", revision: 3 }),
      }),
    ),
  );
});

it("requests private moderation previews only after the reviewer opens the evidence panel", async () => {
  request
    .mockResolvedValueOnce([
      {
        id: "review",
        revision: 2,
        subject: "SALON",
        visibility: "HIDDEN",
        rating: 2,
        photos: "asset",
      },
    ])
    .mockRejectedValueOnce({ status: 404 });
  mount(<ReviewList />);
  const panel = await screen.findByText("Inspect reported photos");
  expect(request).toHaveBeenCalledTimes(1);
  fireEvent.click(panel);
  expect(await screen.findByText("Photo unavailable")).toBeVisible();
  expect(request).toHaveBeenCalledWith(
    "/reviews/queue/review/photos/asset",
    expect.objectContaining({ blob: true, cache: "no-store" }),
  );
});
it("requires a separate fraud confirmation for the selected visit and case", async () => {
  request.mockResolvedValue([]);
  mount(<ReviewList />);
  fireEvent.click(screen.getByText("Restrict eligibility for confirmed fraud"));
  const visit = "acbe9073-afcf-44ce-8632-d61673910593";
  const caseReference = "bcbe9073-afcf-44ce-8632-d61673910594";
  const button = screen.getByText("Restrict this visit");
  fireEvent.change(screen.getByLabelText("Visit UUID"), { target: { value: visit } });
  fireEvent.change(screen.getByLabelText("Independent case UUID"), {
    target: { value: caseReference },
  });
  expect(button).toBeDisabled();
  const consent = screen.getByLabelText(/I verified independent/);
  fireEvent.click(consent);
  expect(button).toBeEnabled();
  fireEvent.change(screen.getByLabelText("Visit UUID"), { target: { value: caseReference } });
  expect(button).toBeDisabled();
  fireEvent.change(screen.getByLabelText("Visit UUID"), { target: { value: visit } });
  fireEvent.click(consent);
  fireEvent.click(button);
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/reviews/eligibility/" + visit + "/restrict",
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({ caseReference, independentlyConfirmed: true }),
      }),
    ),
  );
});
