import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { it, expect, vi, afterEach } from "vitest";
import { useFavorites } from "../lib/favourites";
import { SavedList } from "../SavedList";
import { toast } from "sonner";
vi.mock("sonner", () => ({ toast: { error: vi.fn() } }));
import { request } from "@/lib/api/client";

const store = vi.hoisted(() => ({ state: null }));
vi.mock("@/config/brand", () => ({ dataMode: "http" }));
vi.mock("@/lib/api/client", () => ({
  request: vi.fn(),
  subscribe: () => () => {},
  snapshot: () => store.state,
}));
function Saved() {
  const { isFavorite, toggleFavorite, saving } = useFavorites([["demo"]]);
  return (
    <button
      disabled={saving}
      aria-pressed={isFavorite("demo")}
      onClick={() => toggleFavorite("demo")}
    >
      Save
    </button>
  );
}
afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});
function actor(id) {
  store.state = { sessionId: id, users: [{ id, role: "CUSTOMER" }] };
}
it("rolls back a failed optimistic write and ignores repeated clicks", async () => {
  actor(1);
  let reject;
  request
    .mockResolvedValue({ rows: [] })
    .mockResolvedValueOnce({ rows: [] })
    .mockImplementationOnce(
      () =>
        new Promise((_, fail) => {
          reject = fail;
        }),
    );
  render(
    <QueryClientProvider client={new QueryClient()}>
      <Saved />
      <Saved />
    </QueryClientProvider>,
  );
  await waitFor(() => expect(request).toHaveBeenCalledTimes(1));
  const [one, two] = screen.getAllByText("Save");
  await waitFor(() => expect(one).toBeEnabled());
  fireEvent.click(one);
  await waitFor(() => {
    expect(one).toHaveAttribute("aria-pressed", "true");
  });
  fireEvent.click(two);
  expect(two).toHaveAttribute("aria-pressed", "true");
  expect(request).toHaveBeenCalledTimes(2);
  reject(new Error("failed"));
  await waitFor(() => expect(two).toHaveAttribute("aria-pressed", "false"));
});
it("does not share unavailable saved items when the identity changes", async () => {
  actor(1);
  request
    .mockResolvedValueOnce({
      rows: [
        { id: 3, name: "Studio", staff: 4, slug: "demo", display_name: "Ari", available: false },
      ],
    })
    .mockResolvedValue({ rows: [] });
  const client = new QueryClient();
  const tree = () => (
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <SavedList />
      </MemoryRouter>
    </QueryClientProvider>
  );
  const { rerender } = render(tree());
  expect(await screen.findByText("Unavailable")).toBeVisible();
  expect(screen.queryByText("Book appointment")).toBeNull();
  expect(screen.getByText("Remove")).toBeEnabled();
  actor(2);
  rerender(tree());
  expect(screen.queryByText(/Ari/)).toBeNull();
  expect(await screen.findByText(/No saved/)).toBeVisible();
});
it("stops fetching pages after the signed-in customer changes", async () => {
  actor(1);
  request.mockResolvedValue({ rows: [] }).mockImplementationOnce(async () => {
    actor(2);
    return { rows: [{ id: 42, slug: "demo", staff: null }], more: true };
  });
  const client = new QueryClient();
  render(
    <QueryClientProvider client={client}>
      <Saved />
    </QueryClientProvider>,
  );
  await waitFor(() => expect(client.getQueryState(["favourites", 1])?.status).toBe("error"));
  await waitFor(() => expect(client.getQueryData(["favourites", 2])).toEqual({ rows: [] }));
  expect(request.mock.calls.map(([url]) => url)).toEqual([
    "/favourites?before=0",
    "/favourites?before=0",
  ]);
  expect(client.getQueryData(["favourites", 1])).toBeUndefined();
});

it("limits a large collection to one page and a visible membership check until navigation", async () => {
  actor(1);
  const first = Array.from({ length: 30 }, (_, i) => ({
    id: 10000 - i,
    name: "Shop " + i,
    slug: "shop" + i,
    staff: null,
  }));
  request.mockImplementation(async (url) => {
    if (url === "/favourites?before=0") return { rows: first, more: true, total: 10000 };
    if (url === "/favourites/membership?slug=demo") return { saved: true };
    if (url === "/favourites?before=9971")
      return { rows: [{ slug: "demo", staff: null, name: "Older" }], more: false };
    throw new Error("Unexpected page");
  });
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter>
        <Saved />
        <SavedList />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  await waitFor(() => expect(screen.getByText("Save")).toHaveAttribute("aria-pressed", "true"));
  expect(request).toHaveBeenCalledTimes(2);
  fireEvent.click(screen.getByText("More favourites"));
  expect(await screen.findByText("Older")).toBeVisible();
  fireEvent.click(screen.getByText("Previous favourites"));
  expect(await screen.findByText("Shop 0")).toBeVisible();
  expect(request).toHaveBeenCalledTimes(3);
});

it("offers sign-in and never creates a guest favourite", async () => {
  store.state = null;
  const client = new QueryClient();
  const tree = () => (
    <QueryClientProvider client={client}>
      <Saved />
    </QueryClientProvider>
  );
  const { rerender } = render(tree());
  const button = screen.getByText("Save");
  fireEvent.click(button);
  expect(button).toHaveAttribute("aria-pressed", "false");
  expect(toast.error).toHaveBeenCalledWith(
    expect.stringMatching(/Sign in/),
    expect.objectContaining({ action: expect.objectContaining({ label: "Sign in" }) }),
  );
  expect(request).not.toHaveBeenCalled();
  actor(7);
  request.mockResolvedValue({ rows: [{ slug: "demo", staff: null }] });
  rerender(tree());
  await waitFor(() => expect(button).toHaveAttribute("aria-pressed", "true"));
});
