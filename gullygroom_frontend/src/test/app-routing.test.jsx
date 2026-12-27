import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it } from "vitest";

import { AppRoutes } from "@/App";
import { api, snapshot } from "@/lib/api/client";

function renderApp(initialEntries) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={initialEntries}>
        <AppRoutes />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("App routing & dynamic discovery features", () => {
  beforeEach(async () => {
    await api.command({ kind: "reset" });
  });

  it("renders the home page for / instead of falling back to not found", async () => {
    renderApp(["/"]);
    expect(await screen.findByText(/Your next salon/i)).toBeInTheDocument();
  });

  it("renders discovery sliders, neighborhood filters, and smart occasion planner on /shops", async () => {
    renderApp(["/shops"]);
    expect(await screen.findByRole("heading", { name: /Salons in Jabalpur/i })).toBeInTheDocument();
    expect(
      screen.getByRole("slider", { name: /Maximum distance in kilometers/i }),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Napier Town" })).toBeInTheDocument();

    const aiInput = screen.getByLabelText(/Describe your occasion and preferred day/i);
    fireEvent.change(aiInput, { target: { value: "Haircut & beard tomorrow morning" } });
    fireEvent.click(screen.getByRole("button", { name: /Plan visit/i }));

    expect(
      await screen.findByText(/Showing day-only matches for “Haircut & beard tomorrow morning”/i),
    ).toBeInTheDocument();
    expect(
      await screen.findByText(/Studio 23 — Hair & Co\./i, {}, { timeout: 5000 }),
    ).toBeInTheDocument();
  }, 15000);

  it("renders rating breakdown and lets a customer submit a review after a completed visit", async () => {
    await api.command({ kind: "demoLogin", role: "CUSTOMER" });

    renderApp(["/shops/1"]);
    expect(
      await screen.findByText(/2 verified reviews/i, {}, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByText(/Write a review for The Gentleman’s Studio/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("radio", { name: "4 stars" }));
    fireEvent.change(
      screen.getByPlaceholderText(/Share how the haircut/i),
      {
        target: { value: "Great precision trim and punctual team." },
      },
      15000,
    );
    const submitBtn = screen.getByRole("button", { name: /Submit review/i });
    fireEvent.submit(submitBtn.closest("form"));

    await waitFor(() =>
      expect(snapshot().reviews.some((r) => r.text.includes("Great precision trim"))).toBe(true),
    );
    expect(
      await screen.findByText(/Great precision trim and punctual team\./i),
    ).toBeInTheDocument();
    expect(screen.getByText(/3 verified reviews/i)).toBeInTheDocument();
  }, 15000);

  it("redirects unauthenticated workspace routes to login", async () => {
    renderApp(["/owner/dashboard"]);
    expect(
      await screen.findByRole("heading", { name: /Good to see you again/i }),
    ).toBeInTheDocument();
  });

  it("provides one-tap quick sign-in and password visibility toggle on /login", async () => {
    renderApp(["/login"]);
    expect(
      await screen.findByRole("heading", { name: /One-tap quick sign-in/i }),
    ).toBeInTheDocument();

    const pwInput = screen.getByPlaceholderText(/At least 12 characters/i);
    expect(pwInput).toHaveAttribute("type", "password");

    fireEvent.click(screen.getByRole("button", { name: /Show password/i }));
    expect(pwInput).toHaveAttribute("type", "text");

    fireEvent.click(screen.getByRole("button", { name: /Hide password/i }));
    expect(pwInput).toHaveAttribute("type", "password");

    fireEvent.click(screen.getByRole("button", { name: /Customer/i }));
    expect(await screen.findByRole("heading", { name: /Your appointments/i })).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: /Notifications/i }).length).toBeGreaterThan(0);
  });

  it("shows Quick Re-book in the customer dashboard and schedules an appointment in one tap", async () => {
    await api.command({ kind: "demoLogin", role: "CUSTOMER" });

    renderApp(["/account/bookings"]);
    expect(await screen.findByLabelText(/Appointment summary/i)).toBeInTheDocument();
    expect(screen.getByLabelText(/Next appointment spotlight/i)).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: /Quick Re-book/i })).toBeInTheDocument();
    expect(screen.getAllByText(/Signature haircut/i).length).toBeGreaterThan(0);

    const beforeCount = snapshot().bookings.length;
    const oneTapBtn = screen.getByRole("button", { name: /Book in 1 tap/i });
    fireEvent.click(oneTapBtn);

    expect(
      await screen.findByRole("heading", {
        name: /Your request is with the salon|You’re on the calendar/i,
      }),
    ).toBeInTheDocument();
    expect(snapshot().bookings.length).toBe(beforeCount + 1);
  });

  it("lets customers manage SMS and push notification reminders for upcoming appointments", async () => {
    await api.command({ kind: "demoLogin", role: "CUSTOMER" });

    renderApp(["/account/bookings"]);
    expect(
      await screen.findByRole("heading", { name: /Appointment Reminders/i }),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /^SMS$/i }));
    const phoneInput = await screen.findByLabelText(
      /SMS mobile number for Studio 23 — Hair & Co\./i,
    );
    fireEvent.change(phoneInput, { target: { value: "+91 98260 11223" } });
    fireEvent.click(screen.getByRole("button", { name: /Save SMS/i }));

    await waitFor(() => {
      const upcoming = snapshot().bookings.find((b) => b.id === "seed-upcoming-1");
      expect(upcoming?.reminder?.channel).toBe("SMS");
      expect(upcoming?.reminder?.phone).toBe("+91 98260 11223");
    });

    fireEvent.click(screen.getByRole("button", { name: /Send test reminder/i }));
    await waitFor(() => {
      expect(
        snapshot().notices.some(
          (n) => n.bookingId === "seed-upcoming-1" && n.text.includes("SMS reminder:"),
        ),
      ).toBe(true);
    });
  });

  it("lets customers bookmark salons and view Saved Favorites in header, profile, and favorites view", async () => {
    localStorage.removeItem("gullygroom-favorites-v1");
    localStorage.removeItem("barberbooking-favorites-v1");
    await api.command({ kind: "demoLogin", role: "CUSTOMER" });

    const { unmount } = renderApp(["/shops"]);
    const saveBtn = await screen.findByRole("button", {
      name: /Save The Gentleman’s Studio/i,
    });
    fireEvent.click(saveBtn);
    expect(JSON.parse(localStorage.getItem("gullygroom-favorites-v1") || "[]")).toContain(1);
    unmount();

    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const { Shell } = await import("@/components/shared/shell");
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={["/account/profile"]}>
          <Shell>
            <AppRoutes />
          </Shell>
        </MemoryRouter>
      </QueryClientProvider>,
    );

    expect(screen.getAllByText(/GullyGroom/i).length).toBeGreaterThan(0);
    expect(screen.getAllByRole("link", { name: /Saved Favorites/i }).length).toBeGreaterThanOrEqual(
      2,
    );
    expect(await screen.findByRole("heading", { name: /Saved Favorites/i })).toBeInTheDocument();
    expect(screen.getByText(/1 bookmarked barber shop/i)).toBeInTheDocument();

    const openFavLink = screen.getByRole("link", { name: /Open Saved Favorites/i });
    fireEvent.click(openFavLink);

    expect(await screen.findByRole("heading", { name: /^Saved favorites$/i })).toBeInTheDocument();
    expect(screen.getByText(/The Gentleman’s Studio/i)).toBeInTheDocument();
  });

  it("renders enhanced Owner dashboard summary, KPIs, and quick action tiles", async () => {
    await api.command({ kind: "demoLogin", role: "OWNER" });
    renderApp(["/owner/dashboard"]);

    expect(
      await screen.findByLabelText(/Salon summary/i, {}, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByLabelText(/Quick salon actions/i)).toBeInTheDocument();
    expect(screen.getByText(/Estimated today/i)).toBeInTheDocument();
  });
});
