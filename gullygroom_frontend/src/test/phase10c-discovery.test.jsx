import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, useLocation } from "react-router-dom";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("@/config/brand", async (original) => ({ ...(await original()), dataMode: "http" }));
vi.mock("@/lib/favourites", () => ({
  useFavorites: () => ({
    isFavorite: () => false,
    toggleFavorite: vi.fn(),
    saving: false,
    needsLogin: true,
  }),
}));
import { api } from "@/lib/api/client";
import { PublicDiscovery } from "@/features/public/catalog";
import { Home } from "@/features/public/home";
import { Photo } from "@/components/shared/ui";

function Location() {
  const location = useLocation();
  return <output data-testid="location">{location.search}</output>;
}
function renderDiscovery(url = "/shops") {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[url]}>
        <PublicDiscovery />
        <Location />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}
function renderHome() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={["/"]}>
        <Home />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("connected discovery controls", () => {
  beforeEach(() => {
    vi.spyOn(api, "list").mockImplementation(async (filters) => ({
      items: [
        {
          id: "studio-one",
          slug: "studio-one",
          name: "Studio One",
          area: "Central",
          address: "Central, Jabalpur",
          services: [],
          cover: {},
          image: null,
          gallery: [],
          amenities: [],
          status: "ACTIVE",
          openState: "UNKNOWN",
          startingPricePaise: null,
          matchingStartingPricePaise: null,
          reputation: { votes: 0 },
        },
      ],
      page: filters.page || 0,
      hasNext: filters.page === 0,
      totalElements: 2,
    }));
    vi.stubGlobal(
      "fetch",
      vi.fn(
        async () =>
          new Response(JSON.stringify([{ id: 1, code: "WIFI", name: "Wi-Fi", active: true }]), {
            status: 200,
            headers: { "Content-Type": "application/json" },
          }),
      ),
    );
  });
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("uses supported API parameters and preserves URL state while resetting pagination", async () => {
    renderDiscovery("/shops?q=Studio&page=3&campaign=local");
    expect(
      await screen.findByRole("heading", { name: "Studio One" }, { timeout: 3000 }),
    ).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /^Filters/ }));
    await screen.findByRole("option", { name: "Wi-Fi" });
    fireEvent.change(screen.getByLabelText("Amenity"), { target: { value: "WIFI" } });
    await waitFor(() =>
      expect(api.list).toHaveBeenLastCalledWith(
        expect.objectContaining({ amenity: "WIFI", q: "Studio", page: 0 }),
        expect.anything(),
      ),
    );
    expect(screen.getByTestId("location")).toHaveTextContent("campaign=local");
    expect(screen.getByTestId("location")).not.toHaveTextContent("page=3");
    const card = (
      await screen.findByRole("heading", { name: "Studio One" }, { timeout: 3000 })
    ).closest("article");
    expect(within(card).queryByText(/Services from|Price:/i)).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Sort salons"), { target: { value: "rating" } });
    await waitFor(() =>
      expect(api.list).toHaveBeenLastCalledWith(
        expect.objectContaining({ sort: "rating" }),
        expect.anything(),
      ),
    );
  });

  it("keeps Load more and the guest save action on compact results", async () => {
    renderDiscovery();
    expect(await screen.findByRole("heading", { name: "Studio One" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Sign in to save Studio One" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Load more salons" }));
    await waitFor(() =>
      expect(api.list).toHaveBeenCalledWith(
        expect.objectContaining({ page: 1 }),
        expect.anything(),
      ),
    );
  });

  it("shows a readable supported category and ignores unsupported URL category values", async () => {
    renderDiscovery("/shops?serviceCategory=HAIR");
    expect(await screen.findByRole("heading", { name: "Studio One" })).toBeInTheDocument();
    expect(screen.getByLabelText("Service category")).toHaveValue("HAIR");
    expect(screen.getByRole("button", { name: /^Hair/ })).toBeInTheDocument();
    expect(api.list).toHaveBeenCalledWith(
      expect.objectContaining({ serviceCategory: "HAIR" }),
      expect.anything(),
    );

    cleanup();
    api.list.mockClear();
    renderDiscovery("/shops?serviceCategory=Haircut");
    expect(await screen.findByRole("heading", { name: "Studio One" })).toBeInTheDocument();
    expect(screen.getByLabelText("Service category")).toHaveValue("");
    expect(api.list).toHaveBeenCalledWith(
      expect.objectContaining({ serviceCategory: undefined }),
      expect.anything(),
    );
  });

  it("does not present a failed salon request as zero available salons", async () => {
    api.list.mockRejectedValue(new Error("offline"));
    renderDiscovery();
    expect(await screen.findByText("Salon results unavailable")).toBeInTheDocument();
    expect(screen.queryByText("0 salons")).not.toBeInTheDocument();
    expect(screen.getByRole("alert")).toBeInTheDocument();
  });

  it("hides homepage result counts when the salon request fails", async () => {
    api.list.mockRejectedValue(new Error("offline"));
    renderHome();
    expect(await screen.findByRole("alert")).toHaveTextContent("offline");
    expect(screen.queryByRole("tab", { name: /\(0\)/ })).not.toBeInTheDocument();
  });

  it("labels homepage salon photos as placeholders until usage rights are confirmed", async () => {
    renderHome();
    expect(await screen.findByRole("heading", { name: "Studio One" })).toBeInTheDocument();
    expect(document.querySelector(".shop-photo .home-image-placeholder-tag")).toHaveTextContent(
      "Placeholder image",
    );
  });

  it("uses the original illustration for a connected salon with no cover", () => {
    render(<Photo shop={{ name: "Studio One", image: null, gallery: [], cover: {} }} />);
    expect(
      screen.getByRole("img", { name: "Photo unavailable for Studio One" }),
    ).toBeInTheDocument();
  });
});
