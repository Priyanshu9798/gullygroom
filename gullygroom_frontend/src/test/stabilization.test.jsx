import { it, expect, vi, afterEach } from "vitest";
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react";
import { QueryClientProvider, QueryClient } from "@tanstack/react-query";
import { request, logoutAll } from "@/lib/api/client";
import { Accounts, Sessions } from "../features/workspace/AccessControls";
import WalkIn from "../WalkIn";
import MediaEditor from "../features/media/MediaEditor";
import { upload } from "../features/media/upload";
vi.mock("@/lib/api/client", () => ({ request: vi.fn(), logoutAll: vi.fn() }));
vi.mock("../features/media/upload", () => ({
  validateFile: vi.fn(async () => "png"),
  upload: vi.fn(),
}));
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.resetAllMocks();
  localStorage.clear();
});
it("marks the current session and confirms revocation and logout", async () => {
  vi.spyOn(window, "confirm").mockReturnValue(true);
  request
    .mockResolvedValueOnce([
      { id: "a", current: true },
      { id: "b", current: false },
    ])
    .mockResolvedValueOnce(null)
    .mockResolvedValueOnce([]);
  render(<Sessions />);
  fireEvent.click(screen.getByText("List sessions"));
  expect(await screen.findByText(/Current session/)).toBeTruthy();
  fireEvent.click(screen.getByText("Revoke session"));
  expect(await screen.findByText(/Session revoked/)).toBeTruthy();
  expect(request).toHaveBeenCalledWith("/users/me/sessions/b", { method: "DELETE" });
  fireEvent.click(screen.getByText("Sign out all devices"));
  expect(logoutAll).toHaveBeenCalledOnce();
});
it("does not offer admin mutation or post a cancelled action", async () => {
  vi.spyOn(window, "prompt").mockReturnValue("Investigate");
  vi.spyOn(window, "confirm").mockReturnValue(false);
  request.mockResolvedValue({
    rows: [
      { id: 1, role: "ADMIN", email: "admin1@test.invalid", status: "ACTIVE" },
      { id: 2, role: "STAFF", email: "admin2@test.invalid", status: "ACTIVE" },
    ],
  });
  render(<Accounts />);
  fireEvent.change(screen.getByLabelText(/Account email/), { target: { value: "admin" } });
  fireEvent.click(screen.getByText("Find accounts"));
  fireEvent.click(await screen.findByText("SUSPENDED"));
  expect(request).toHaveBeenCalledTimes(1);
});
it.each(["GALLERY", "PORTFOLIO"])("replaces at capacity for %s", async (kind) => {
  URL.createObjectURL = vi.fn(() => "blob:example");
  URL.revokeObjectURL = vi.fn();
  request.mockResolvedValue({
    enabled: true,
    maxBytes: 1000,
    capacity: 1,
    items: [{ id: "previous", kind }],
  });
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MediaEditor title="Test" target={1} shop={1} kind={kind} />
    </QueryClientProvider>,
  );
  fireEvent.click(await screen.findByText("Replace photo 1"));
  fireEvent.change(screen.getByLabelText("Test files"), {
    target: { files: [new File(["sample"], "a.png")] },
  });
  fireEvent.click(await screen.findByText("Upload 1"));
  await waitFor(() => expect(upload.mock.calls[0][3]).toBe("previous"));
});
it("keeps identities out of storage and continues after a conflicting walk-in", async () => {
  vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
  const refresh = vi.fn();
  request
    .mockResolvedValueOnce([{ staff: 1, chair: 1, service: 1, treatment: "Trim" }])
    .mockRejectedValueOnce({ status: 409 })
    .mockResolvedValueOnce({});
  const { container } = render(<WalkIn scope="first" shop={1} refresh={refresh} />);
  await screen.findByText(/Trim/);
  for (const hour of [10, 11]) {
    fireEvent.change(screen.getByPlaceholderText("Customer name"), {
      target: { value: "Secret Person" },
    });
    fireEvent.change(screen.getByPlaceholderText("Optional phone"), {
      target: { value: "9999999999" },
    });
    fireEvent.change(container.querySelector("[name=time]"), {
      target: { value: "2099-02-02T" + hour + ":00" },
    });
    fireEvent.submit(container.querySelector("form"));
  }
  expect(JSON.stringify(localStorage)).not.toMatch(/Secret Person|9999999999/);
  fireEvent(window, new Event("online"));
  await waitFor(() => expect(refresh).toHaveBeenCalledOnce());
  expect(await screen.findByText(/Review conflict/)).toBeTruthy();
  expect(JSON.parse(localStorage.getItem("visitQueue.first.1"))).toHaveLength(1);
});

it("distinguishes disabled media from transient failure and retries", async () => {
  request.mockRejectedValueOnce(new Error("Unavailable")).mockResolvedValueOnce({ enabled: false });
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MediaEditor title="Avatar" target={1} kind="AVATAR" />
    </QueryClientProvider>,
  );
  fireEvent.click(await screen.findByText("Retry"));
  expect(await screen.findByText(/Uploads are disabled/)).toBeVisible();
});
it("retains the active walk-in in memory when storage quota is exhausted", async () => {
  vi.spyOn(navigator, "onLine", "get").mockReturnValue(false);
  vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => {
    throw new Error("quota");
  });
  request.mockResolvedValue([{ staff: 1, chair: 1, service: 1, treatment: "Trim" }]);
  const { container } = render(<WalkIn scope="first" shop={1} refresh={vi.fn()} />);
  await screen.findByText(/Trim/);
  fireEvent.change(screen.getByPlaceholderText("Customer name"), { target: { value: "Temp" } });
  fireEvent.change(container.querySelector("[name=time]"), {
    target: { value: "2099-02-02T11:00" },
  });
  fireEvent.submit(container.querySelector("form"));
  expect(await screen.findByText(/Could not save drafts/)).toBeInTheDocument();
  expect(screen.getByText(/1 provisional/)).toBeInTheDocument();
});

it("requires re-entry after logout and never backdates an elapsed draft on online startup", async () => {
  const id = crypto.randomUUID();
  const key = "visitQueue.identity.1";
  localStorage.setItem(
    key,
    JSON.stringify([
      {
        id,
        name: "Old guest",
        phone: "1111111111",
        created: Date.now(),
        offline: true,
        method: "CASH",
        pick: {
          shop: 1,
          services: [1],
          staff: 1,
          chair: 1,
          mode: "SPECIFIC",
          start: "2020-01-01T03:30:00.000Z",
        },
      },
    ]),
  );
  request.mockResolvedValue([{ staff: 1, chair: 1, service: 1, treatment: "Trim" }]);
  const first = render(<WalkIn scope="other" shop={1} refresh={vi.fn()} />);
  await screen.findByText(/Trim/);
  expect(screen.queryByText(/Review and retry/)).toBeNull();
  expect(localStorage.getItem(key)).not.toMatch(/Old guest|1111111111/);
  first.unmount();
  const refresh = vi.fn();
  const { container } = render(<WalkIn scope="identity" shop={1} refresh={refresh} />);
  await screen.findByText(/Trim/);
  expect(screen.getByText(/09:00.*IST/)).toBeTruthy();
  fireEvent.click(screen.getByText("Review and retry"));
  const name = screen.getByPlaceholderText("Customer name");
  expect(name.value).toBe("");
  fireEvent.change(name, { target: { value: "New entry" } });
  fireEvent.submit(container.querySelector("form"));
  await screen.findByText(/Choose a future start/);
  expect(request.mock.calls.some(([path]) => path === "/visits/walk")).toBe(false);
  fireEvent.click(screen.getByText("Review and retry"));
  fireEvent.change(container.querySelector("[name=time]"), {
    target: { value: "2099-01-01T09:00" },
  });
  fireEvent.submit(container.querySelector("form"));
  await waitFor(() => expect(refresh).toHaveBeenCalledOnce());
  const body = JSON.parse(request.mock.calls.find(([path]) => path === "/visits/walk")[1].body);
  expect(body.id).toBe(id);
  expect(body.pick.start).toBe("2099-01-01T03:30:00.000Z");
});

it("invalidates the separately cached salon detail after removing a cover", async () => {
  vi.spyOn(window, "confirm").mockReturnValue(true);
  const client = new QueryClient();
  const detail = ["shop", "synthetic"];
  client.setQueryData(detail, { cover: { 640: "/old" } });
  request.mockResolvedValue({
    enabled: true,
    maxBytes: 1000,
    capacity: 1,
    items: [{ id: "previous", kind: "COVER" }],
  });
  render(
    <QueryClientProvider client={client}>
      <MediaEditor title="Cover" target={1} shop={1} kind="COVER" />
    </QueryClientProvider>,
  );
  fireEvent.click(await screen.findByText("Delete"));
  await waitFor(() =>
    expect(request).toHaveBeenCalledWith("/media/previous", { method: "DELETE" }),
  );
  await waitFor(() => expect(client.getQueryState(detail).isInvalidated).toBe(true));
});
