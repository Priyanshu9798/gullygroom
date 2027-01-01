import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";

vi.mock("@/config/brand", async (original) => ({
  ...(await original()),
  dataMode: "http",
}));
vi.mock("@/features/media/OptimizedImage", () => ({
  default: (props) => <img {...props} />,
}));

import { CinematicHero } from "@/features/public/CinematicHero";

function CurrentSearch() {
  const location = useLocation();
  return <output aria-label="Current search">{location.search}</output>;
}

describe("live homepage search", () => {
  it("keeps salon, service, and area searches in their supported parameters", () => {
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={["/"]}>
          <Routes>
            <Route path="/" element={<CinematicHero />} />
            <Route path="/shops" element={<CurrentSearch />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    );

    fireEvent.change(screen.getByLabelText("Location"), { target: { value: "Napier Town" } });
    fireEvent.change(screen.getByLabelText("Service"), { target: { value: "Beard trim" } });
    fireEvent.change(screen.getByRole("searchbox", { name: "Search salon names" }), {
      target: { value: "Studio One" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Find a salon" }));

    const params = new URLSearchParams(screen.getByLabelText("Current search").textContent);
    expect(params.get("q")).toBe("Studio One");
    expect(params.get("serviceQ")).toBe("Beard trim");
    expect(params.get("area")).toBe("Napier Town");
  });
});
