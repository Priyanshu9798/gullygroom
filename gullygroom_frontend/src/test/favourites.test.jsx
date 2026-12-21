import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { it, expect, vi, afterEach } from "vitest";
import { useFavorites } from "../lib/favourites";
import { SavedList } from "../SavedList";
import { request } from "@/lib/api/client";

const store = vi.hoisted(() => ({ state: null }));
vi.mock("@/config/brand", () => ({ dataMode: "http" }));
vi.mock("@/lib/api/client", () => ({
  request: vi.fn(),
  subscribe: () => () => {},
  snapshot: () => store.state,
}));
function Saved() {
  const { isFavorite, toggleFavorite, query } = useFavorites();
  return (
    <button
      disabled={query.isPending}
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
  await waitFor(() => expect(client.getQueryData(["favourites", 2])).toEqual([]));
  expect(request.mock.calls.map(([url]) => url)).toEqual([
    "/favourites?before=0",
    "/favourites?before=0",
  ]);
  expect(client.getQueryData(["favourites", 1])).toBeUndefined();
});
