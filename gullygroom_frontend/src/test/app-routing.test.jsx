import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it } from "vitest";

import { AppRoutes } from "@/App";
import { Shell } from "@/components/shared/shell";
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
    expect(
      await screen.findByRole("heading", { name: /Look good.*Feel like you/i }),
    ).toBeInTheDocument();
    expect(document.querySelector(".market-hero-chair img")).toHaveAttribute(
      "src",
      "/chair-poster.svg",
    );
  });

  it("keeps homepage search connected to the existing salon discovery route", async () => {
    renderApp(["/"]);
    fireEvent.change(screen.getByRole("combobox", { name: /Search salons, services or areas/i }), {
      target: { value: "Haircut" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Find a salon/i }));
    expect(await screen.findByRole("heading", { name: /Salons in Jabalpur/i })).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: /Search salons, services or areas/i })).toHaveValue(
      "Haircut",
    );
  });

  it("renders discovery sliders, neighborhood filters, and smart occasion planner on /shops", async () => {
    renderApp(["/shops"]);
    expect(await screen.findByRole("heading", { name: /Salons in Jabalpur/i })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /^Filters/i }));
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

  it("shows public salon team profiles when demo data is hydrated", async () => {
    await api.command({ kind: "demoLogin", role: "CUSTOMER" });
    renderApp(["/shops/1"]);
    expect(await screen.findByRole("heading", { name: "Meet the team" })).toBeInTheDocument();
    expect(await screen.findByText("Arjun Patel")).toBeInTheDocument();
    expect(screen.getByText("Kabir Khan")).toBeInTheDocument();
    expect(screen.queryByText(/No team profiles are listed/)).not.toBeInTheDocument();
  });

  it("shows an honest salon team empty state when no staff data is available", async () => {
    snapshot().staff = [];
    renderApp(["/shops/1"]);
    expect(await screen.findByRole("heading", { name: "Meet the team" })).toBeInTheDocument();
    expect(screen.getByRole("status")).toHaveTextContent("No team profiles are listed");
    expect(screen.queryByRole("button", { name: /Select stylist/ })).not.toBeInTheDocument();
  });

  it("keeps the salon header review count aligned with the verified review section", async () => {
    renderApp(["/shops/1"]);
    await screen.findByRole("heading", { name: /The Gentleman’s Studio/i });
    expect(document.querySelector(".detail-meta")).toHaveTextContent("2 reviews");
    expect(screen.getByRole("heading", { name: /Reviews & ratings \(2\)/i })).toBeInTheDocument();
  });

  it("keeps the mock catalogue's supported category controls and compact salon cards", async () => {
    renderApp(["/shops"]);
    expect(await screen.findByRole("heading", { name: /Salons in Jabalpur/i })).toBeInTheDocument();
    const haircut = screen.getByRole("button", { name: "Haircut" });
    fireEvent.click(haircut);
    expect(haircut).toHaveAttribute("aria-pressed", "true");
    await waitFor(() =>
      expect(document.querySelector(".discovery-compact-grid")).toBeInTheDocument(),
    );
  });

  it("replaces the public mobile bottom navigation only on a salon detail route", async () => {
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={["/shops/1"]}>
          <Shell>
            <AppRoutes />
          </Shell>
        </MemoryRouter>
      </QueryClientProvider>,
    );
    expect(
      await screen.findByRole("heading", { name: /The Gentleman’s Studio/i }),
    ).toBeInTheDocument();
    expect(document.querySelector('nav[aria-label="Mobile navigation"]')).toHaveAttribute("hidden");
    expect(document.querySelector(".salon-mobile-book a")).toHaveAttribute(
      "href",
      "/booking/1/services",
    );
  });

  it("hides mobile navigation on booking routes and restores it elsewhere", () => {
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const showShell = (route) =>
      render(
        <QueryClientProvider client={queryClient}>
          <MemoryRouter initialEntries={[route]}>
            <Shell>
              <div>Route content</div>
            </Shell>
          </MemoryRouter>
        </QueryClientProvider>,
      );
    const booking = showShell("/booking/1/services");
    expect(document.querySelector('nav[aria-label="Mobile navigation"]')).toHaveAttribute("hidden");
    booking.unmount();
    showShell("/shops");
    expect(document.querySelector('nav[aria-label="Mobile navigation"]')).not.toHaveAttribute(
      "hidden",
    );
  });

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
      await screen.findByRole("heading", { name: /Good to see you again/i }, { timeout: 10000 }),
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
    expect(
      await screen.findByRole("heading", { name: /Your grooming space/i }),
    ).toBeInTheDocument();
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

  it("places the next customer visit before booking summaries and keeps saved salons reachable", async () => {
    await api.command({ kind: "demoLogin", role: "CUSTOMER" });
    renderApp(["/account/bookings"]);
    const visit = await screen.findByLabelText("Next appointment spotlight");
    const summary = screen.getByLabelText("Appointment summary");
    expect(visit.compareDocumentPosition(summary) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(screen.getByRole("heading", { name: "Your saved salons" })).toBeInTheDocument();
    fireEvent.click(screen.getByText("More customer options"));
    const mobile = within(screen.getByRole("navigation", { name: "More workspace options" }));
    expect(mobile.getByRole("link", { name: "Saved favorites" })).toHaveAttribute(
      "href",
      "/account/favorites",
    );
    expect(mobile.getByRole("link", { name: "My profile" })).toHaveAttribute(
      "href",
      "/account/profile",
    );
    expect(screen.getByText("More customer options")).toBeInTheDocument();
  });

  it("shows owner decisions and schedule before management shortcuts", async () => {
    await api.command({ kind: "demoLogin", role: "OWNER" });
    renderApp(["/owner/dashboard"]);
    const decisions = await screen.findByRole(
      "heading",
      { name: "Requires your attention" },
      { timeout: 5000 },
    );
    const shortcuts = screen.getByLabelText("Quick salon actions");
    expect(
      decisions.compareDocumentPosition(shortcuts) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    fireEvent.click(screen.getByText("More owner options"));
    const mobile = within(screen.getByRole("navigation", { name: "More workspace options" }));
    expect(mobile.getByRole("link", { name: "Calendar" })).toHaveAttribute(
      "href",
      "/owner/calendar",
    );
    expect(mobile.getByRole("link", { name: "Staff" })).toHaveAttribute("href", "/owner/staff");
  }, 15000);

  it("leads the staff workspace with the next assigned appointment and today's timeline", async () => {
    await api.command({ kind: "demoLogin", role: "STAFF" });
    renderApp(["/staff/dashboard"]);
    const next = await screen.findByRole("heading", { name: "Next appointment" });
    const timeline = screen.getByRole("heading", { name: "Today's timeline" });
    expect(next.compareDocumentPosition(timeline) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    fireEvent.click(screen.getByText("More staff options"));
    const mobile = within(screen.getByRole("navigation", { name: "More workspace options" }));
    expect(mobile.getByRole("link", { name: "My agenda" })).toHaveAttribute(
      "href",
      "/staff/dashboard",
    );
    expect(mobile.getByRole("link", { name: "My profile" })).toHaveAttribute(
      "href",
      "/staff/profile",
    );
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
    expect(document.querySelector('nav[aria-label="Mobile navigation"]')).toHaveAttribute("hidden");
    expect(screen.getByText("More customer options")).toBeInTheDocument();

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
    expect(
      document.querySelectorAll(".workspace-main .empty-state--compact").length,
    ).toBeGreaterThan(0);
  });

  it("keeps Staff dashboard empty states compact", async () => {
    await api.command({ kind: "demoLogin", role: "STAFF" });
    renderApp(["/staff/dashboard"]);
    expect(await screen.findByRole("heading", { name: /Your day, Arjun/i })).toBeInTheDocument();
    expect(document.querySelectorAll(".workspace-main .empty-state--compact")).toHaveLength(2);
  });
});
