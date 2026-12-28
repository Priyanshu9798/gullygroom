import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

const shop = {
  id: "studio-one",
  slug: "studio-one",
  name: "Studio One",
  description: "Independent salon.",
  address: "12 Market Road, Jabalpur",
  cover: {},
  amenities: [{ id: 1, code: "WIFI", name: "Wi-Fi", active: true }],
  businessHours: [],
  phone: "1234567890",
};
const apiShop = vi.fn();
const request = vi.fn();
vi.mock("@/lib/api/client", () => ({
  api: { shop: (...args) => apiShop(...args) },
  request: (...args) => request(...args),
}));
vi.mock("@/lib/favourites", () => ({
  useFavorites: () => ({
    isFavorite: () => false,
    toggleFavorite: vi.fn(),
    saving: false,
    needsLogin: false,
  }),
}));
vi.mock("@/features/operations/directory", () => ({
  Directory: () => (
    <div id="service-menu">
      <a href="/booking/studio-one/services?services=1">Choose this service</a>
    </div>
  ),
}));
vi.mock("@/VisitReview", () => ({
  PublishedReviews: () => <section id="reviews">Published reviews</section>,
}));

import { PublicShopDetail } from "@/features/public/PublicShopDetail";

function renderDetail() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <PublicShopDetail id="studio-one" />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("connected salon detail presentation", () => {
  beforeEach(() => {
    apiShop.mockReset();
    request.mockReset();
    apiShop.mockResolvedValue(shop);
    request.mockImplementation((path) =>
      path.endsWith("/media")
        ? Promise.resolve([
            { id: 9, kind: "GALLERY", sources: { 640: "https://example.test/photo.webp" } },
          ])
        : Promise.resolve({ summary: { count: 0, average: null }, rows: [] }),
    );
  });

  it("shows only supplied address, amenities and the existing booking entry point", async () => {
    renderDetail();
    expect(await screen.findByRole("heading", { name: "Studio One" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Get directions" })).toHaveAttribute(
      "href",
      expect.stringContaining("12%20Market%20Road%2C%20Jabalpur"),
    );
    expect(screen.getByText("Wi-Fi")).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: "Book appointment" })[0]).toHaveAttribute(
      "href",
      "/booking/studio-one/services",
    );
    expect(screen.queryByText(/Open now|discount/i)).not.toBeInTheDocument();
    expect(await screen.findByText("No verified reviews yet")).toBeInTheDocument();
  });

  it("opens the actual media gallery and exposes navigation and close controls", async () => {
    renderDetail();
    fireEvent.click(await screen.findByRole("button", { name: "View salon photo 1" }));
    expect(screen.getByRole("dialog")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Previous photo" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Close" })).toBeInTheDocument();
  });

  it("does not claim a copied link when clipboard access fails", async () => {
    Object.defineProperty(navigator, "share", { value: undefined, configurable: true });
    Object.defineProperty(navigator, "clipboard", {
      value: { writeText: () => Promise.reject(new Error("denied")) },
      configurable: true,
    });
    renderDetail();
    fireEvent.click(await screen.findByRole("button", { name: "Share salon" }));
    await waitFor(() =>
      expect(screen.getByRole("status")).toHaveTextContent("Could not copy the salon link"),
    );
  });
});
