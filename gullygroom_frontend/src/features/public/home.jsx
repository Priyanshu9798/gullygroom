// The home page: big photo with search, categories, featured salons, how it works and questions.

import { useState } from "react";
import { Link } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import {
  ArrowRight,
  Scissors,
  Sparkles,
  Paintbrush,
  Flower2,
  Heart,
  Crown,
  Leaf,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { ShopCard } from "./catalog";
import { CinematicHero } from "./CinematicHero";
import { PhotoEditorial, IllustratedEditorial } from "./HomeArtwork";
import { ErrorState, Empty } from "@/components/shared/ui";
import { useStore } from "@/lib/api/hooks";
import { api } from "@/lib/api/client";
import { isOpen, rating } from "@/mocks/engine";
import { useLiveNow } from "@/lib/utils";
import { brand, dataMode } from "@/config/brand";

// The category shortcuts shown under the big photo.
const categories = [
  { name: "Haircut", icon: Scissors },
  { name: "Beard", icon: Paintbrush },
  { name: "Hair color", icon: Sparkles },
  { name: "Facial", icon: Flower2 },
  { name: "Spa", icon: Leaf },
  { name: "Bridal/Makeup", label: "Bridal & makeup", icon: Crown },
  { name: "Women's grooming", label: "Women’s grooming", icon: Heart },
];

const featuredTabs = [
  { key: "ALL", label: "Featured" },
  { key: "OPEN", label: "Open now" },
  { key: "TOP", label: "Top rated" },
  { key: "GENTS", label: "Men’s" },
  { key: "LADIES", label: "Women’s" },
  { key: "UNISEX", label: "Unisex" },
];

// The home page itself.
export function Home() {
  const state = useStore();
  const now = useLiveNow();
  const [featuredFilter, setFeaturedFilter] = useState("ALL");

  const shops = useQuery({
    queryKey: ["shops", "featured"],
    queryFn: () => api.list({}),
    staleTime: 60000,
  });

  const allItems = shops.data?.items ?? [];
  const openCount = allItems.filter((s) => isOpen(s, now)).length;

  const filteredItems = (() => {
    const base = [...allItems];
    if (featuredFilter === "OPEN") return base.filter((s) => isOpen(s, now));
    if (featuredFilter === "TOP") {
      return state
        ? base.sort(
            (a, b) => (rating(state, b.id).average ?? 0) - (rating(state, a.id).average ?? 0),
          )
        : base;
    }
    if (["GENTS", "LADIES", "UNISEX"].includes(featuredFilter)) {
      return base.filter((s) => s.type === featuredFilter);
    }
    return base;
  })();

  const countFor = (key) => {
    if (key === "ALL" || key === "TOP") return allItems.length;
    if (key === "OPEN") return openCount;
    return allItems.filter((s) => s.type === key).length;
  };

  return (
    <>
      <CinematicHero />
      <div className="home-benefits" aria-label="How GullyGroom helps">
        <div className="container-page">
          <span>Discover local salons</span>
          <span>Compare services and prices</span>
          <span>Choose an available visit</span>
        </div>
      </div>
      <section className="section container-page home-service-section" id="home-services">
        <div className="section-title">
          <div>
            <div className="eyebrow">Explore services</div>
            <h2>A little care goes a long way.</h2>
          </div>
          <Link className="text-xs font-semibold text-primary flex items-center gap-2" to="/shops">
            Explore all <ArrowRight size={15} />
          </Link>
        </div>
        <div className="categories">
          {categories.map((c) => (
            <Button key={c.name} variant="outline" className="category-button" asChild>
              <Link to={`/shops?category=${encodeURIComponent(c.name)}`}>
                <span className="category-icon">
                  <c.icon />
                </span>
                {c.label || c.name}
              </Link>
            </Button>
          ))}
        </div>
      </section>
      <section className="section featured-band" id="home-salons">
        <div className="container-page">
          <div className="section-title">
            <div>
              <div className="eyebrow">Salons in {brand.city}</div>
              <h2>Great grooming, closer to home.</h2>
              <p>Explore salon profiles, services and current details.</p>
            </div>
            <Button variant="outline" size="sm" asChild>
              <Link to="/shops">
                View all salons <ArrowRight />
              </Link>
            </Button>
          </div>
          <div className="tabs-row" role="tablist" aria-label="Filter featured salons">
            {featuredTabs
              .filter((tab) => dataMode === "mock" || !["TOP", "OPEN"].includes(tab.key))
              .map((tab) => (
                <Button
                  key={tab.key}
                  type="button"
                  role="tab"
                  aria-selected={featuredFilter === tab.key}
                  size="sm"
                  variant={featuredFilter === tab.key ? "default" : "outline"}
                  onClick={() => setFeaturedFilter(tab.key)}
                >
                  {tab.label} ({countFor(tab.key)})
                </Button>
              ))}
          </div>
          {shops.isPending ? (
            <div className="shop-grid">
              {[1, 2, 3].map((n) => (
                <div className="skeleton-card" key={n} />
              ))}
            </div>
          ) : shops.error ? (
            <ErrorState error={shops.error} retry={() => void shops.refetch()} />
          ) : filteredItems.length ? (
            <div className="shop-grid">
              {filteredItems.slice(0, 3).map((shop) => (
                <ShopCard shop={shop} key={shop.id} />
              ))}
            </div>
          ) : (
            <Empty
              title="No salons match this quick filter right now"
              description="Try switching back to all featured salons or explore the full directory."
              action={
                <Button variant="outline" onClick={() => setFeaturedFilter("ALL")}>
                  Show all salons
                </Button>
              }
            />
          )}
        </div>
      </section>
      <PhotoEditorial />
      <section className="section container-page" id="home-how">
        <div className="section-title">
          <div>
            <div className="eyebrow">How GullyGroom works</div>
            <h2>Your next appointment, made simple.</h2>
          </div>
        </div>
        <div className="steps">
          {[
            {
              title: "Find your place",
              text: "Explore salons, compare services and choose the right fit for you.",
            },
            {
              title: "Pick your time",
              text: "Review services and available times in the salon's booking flow.",
            },
            {
              title: "Show up. Feel good.",
              text: "Visit your salon and enjoy your appointment. Payment details are shown during booking.",
            },
          ].map((s, i) => (
            <div className="step" key={s.title}>
              <div className="step-number">0{i + 1}</div>
              <h3>{s.title}</h3>
              <p>{s.text}</p>
            </div>
          ))}
        </div>
      </section>
      <IllustratedEditorial />
      <section className="owner-band">
        <div className="container-page">
          <div>
            <h2>Your talent. A bigger reach.</h2>
            <p>
              Set up your salon profile, services and appointment schedule in the owner workspace.
            </p>
          </div>
          <Button asChild size="lg">
            <Link to="/register/owner">
              List your salon <ArrowRight />
            </Link>
          </Button>
        </div>
      </section>
      <section className="section container-page">
        <div className="two-col">
          <div>
            <div className="eyebrow">A few things to know</div>
            <h2 className="text-2xl font-semibold">Before you take a seat</h2>
            <p className="text-sm text-muted-foreground mt-3">Clear answers. No surprises.</p>
          </div>
          <div>
            {[
              {
                q: "Do I need to pay online?",
                a:
                  dataMode === "http"
                    ? "Some bookings require a small online advance. Checkout shows the amount before you pay; any remaining balance is paid directly to the salon."
                    : "No. This demo records the booking and you pay the salon directly at your appointment.",
              },
              {
                q: "Can I book more than one service?",
                a: "Yes, when one eligible stylist can provide all the selected services in the same appointment.",
              },
              {
                q: "Are these real salons?",
                a:
                  dataMode === "mock"
                    ? "In local demo mode, salons, images, reviews and accounts are sample data stored in this browser."
                    : "Salon listings and availability come from the connected GullyGroom service. Check each listing for current details.",
              },
              {
                q: "What if my plans change?",
                a:
                  dataMode === "http"
                    ? "Open your appointment to see the available cancellation or rescheduling actions and any applicable refund details."
                    : "You can cancel an upcoming appointment or reschedule once at least three hours before its start.",
              },
            ].map((x) => (
              <details className="border-b border-border py-2 text-xs" key={x.q}>
                <summary className="font-semibold cursor-pointer min-h-[44px] flex items-center justify-between gap-2 text-sm sm:text-xs">
                  {x.q}
                </summary>
                <p className="mt-1 pb-2 text-muted-foreground leading-7">{x.a}</p>
              </details>
            ))}
          </div>
        </div>
      </section>
      <section className="home-final-cta" aria-labelledby="home-final-title">
        <div className="container-page">
          <div>
            <span className="eyebrow">Good grooming. Your time.</span>
            <h2 id="home-final-title">Make time for yourself.</h2>
            <p>Explore local salons and find a visit that works for you.</p>
          </div>
          <Button asChild size="lg">
            <Link to="/shops">
              Explore salons <ArrowRight size={16} />
            </Link>
          </Button>
        </div>
      </section>
    </>
  );
}
