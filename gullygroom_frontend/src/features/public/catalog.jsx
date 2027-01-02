import { PublishedReviews } from "@/VisitReview";
// Public salon pages: the search box, salon cards, the salon list with filters, and one salon's detail page.

import { useEffect, useRef, useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { useInfiniteQuery, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Search,
  X,
  ArrowUpRight,
  MapPin,
  Star,
  ArrowRight,
  SlidersHorizontal,
  Clock,
  Check,
  Plus,
  ChevronRight,
  Heart,
  CalendarClock,
  Sparkles,
  Navigation,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { request } from "@/lib/api/client";
import { withGallery } from "@/features/media/presets";
import { Photo, Empty, ErrorState, StatusBadge, Modal } from "@/components/shared/ui";
import { Directory } from "@/features/operations/directory";
import { PublicShopDetail } from "./PublicShopDetail";
import { GroomingMark } from "./GroomingArtwork";
import { ShopReviews } from "./reviews";
import { useStore } from "@/lib/api/hooks";
import { api } from "@/lib/api/client";
import {
  shopOpenSummary,
  shopDistance,
  rating,
  defaultWeek,
  describeDay,
  weekday,
  availability,
} from "@/mocks/engine";
import { useFavorites } from "@/lib/favourites";
import { useLiveNow } from "@/lib/utils";
import {
  money,
  moneyExact,
  brand,
  indiaDate,
  nextDate,
  formatDate,
  formatTime,
  dataMode,
} from "@/config/brand";

const NEIGHBORHOODS = ["Napier Town", "Wright Town", "Civil Lines", "Gorakhpur", "Vijay Nagar"];
const SERVICE_CATEGORY_LABELS = Object.freeze({
  HAIR: "Hair",
  BEARD: "Beard",
  FACE: "Face",
  KIDS: "Kids",
  OTHER: "Other",
});
const AI_EXAMPLES = [
  "Marriage today evening",
  "Haircut & beard tomorrow morning",
  "Facial & spa this afternoon",
  "Bridal makeup tomorrow",
];

function buildBookingUrl(shopId, step, opts = {}) {
  const params = new URLSearchParams();
  if (opts.services) params.set("services", opts.services);
  if (opts.staff) params.set("staff", String(opts.staff));
  if (opts.date) params.set("date", opts.date);
  if (opts.start) params.set("start", opts.start);
  const qs = params.toString();
  return `/booking/${shopId}/${step}${qs ? `?${qs}` : ""}`;
}

function buildShopsUrl(nextFilters) {
  const params = new URLSearchParams();
  Object.entries(nextFilters).forEach(([key, val]) => {
    if (
      val !== undefined &&
      val !== "" &&
      val !== false &&
      !(key === "page" && Number(val) === 0)
    ) {
      params.set(key, String(val));
    }
  });
  const qs = params.toString();
  return `/shops${qs ? `?${qs}` : ""}`;
}

// The search box with instant suggestions and optional live filter-as-you-type.
export function SearchBar({
  initial = "",
  hero = false,
  live = false,
  onSearch,
  placeholder = "Salon, service or area…",
}) {
  const [text, setText] = useState(initial);
  const [focused, setFocused] = useState(false);
  const [debounced, setDebounced] = useState("");
  const [active, setActive] = useState(-1);
  const state = useStore();
  const skipFirst = useRef(true);

  useEffect(() => {
    setText(initial);
  }, [initial]);

  useEffect(() => {
    const t = setTimeout(() => setDebounced(text), 220);
    return () => clearTimeout(t);
  }, [text]);

  useEffect(() => {
    if (!live) return undefined;
    if (skipFirst.current) {
      skipFirst.current = false;
      return undefined;
    }
    const timer = setTimeout(() => {
      if (text !== initial) {
        onSearch(text);
      }
    }, 260);
    return () => clearTimeout(timer);
  }, [live, text, initial, onSearch]);

  const suggestions =
    state && debounced.length > 1
      ? state.shops
          .filter((x) => x.approval === "APPROVED" && x.operational !== "SUSPENDED")
          .flatMap((x) => [
            x.name,
            x.area,
            ...x.services.filter((v) => v.active).map((v) => v.name),
          ])
          .filter((x) => x.toLowerCase().includes(debounced.toLowerCase()))
          .filter((v, i, a) => a.indexOf(v) === i)
          .slice(0, 5)
      : [];

  return (
    <form
      className={`search-box ${hero ? "hero-search" : ""}`}
      onSubmit={(e) => {
        e.preventDefault();
        onSearch(active >= 0 ? (suggestions[active] ?? text) : text);
        setFocused(false);
      }}
    >
      <Search size={18} />
      <input
        aria-label={dataMode === "http" ? "Search salon names" : "Search salons, services or areas"}
        placeholder={placeholder}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setActive(-1);
        }}
        onFocus={() => setFocused(true)}
        onBlur={() => setTimeout(() => setFocused(false), 150)}
        role={dataMode === "mock" ? "combobox" : "searchbox"}
        aria-expanded={dataMode === "mock" ? focused && debounced.length > 1 : undefined}
        aria-controls={dataMode === "mock" ? "search-suggestions" : undefined}
        aria-autocomplete={dataMode === "mock" ? "list" : undefined}
        onKeyDown={(e) => {
          if (e.key === "ArrowDown") {
            e.preventDefault();
            setActive((a) => Math.min(a + 1, suggestions.length - 1));
          }
          if (e.key === "ArrowUp") {
            e.preventDefault();
            setActive((a) => Math.max(a - 1, 0));
          }
          if (e.key === "Escape") setFocused(false);
        }}
      />
      {text && (
        <Button
          type="button"
          variant="ghost"
          size="icon"
          aria-label="Clear search"
          onClick={() => {
            setText("");
            if (!hero) onSearch("");
          }}
        >
          <X size={14} />
        </Button>
      )}
      <Button className="search-cta">
        {hero ? "Find a salon" : "Search"}
        <ArrowRight size={14} />
      </Button>
      {state && focused && debounced.length > 1 && (
        <div className="suggestions" id="search-suggestions" role="listbox">
          {suggestions.length ? (
            suggestions.map((v, i) => (
              <Button
                key={v}
                type="button"
                role="option"
                aria-selected={i === active}
                variant={i === active ? "secondary" : "ghost"}
                className="w-full justify-start text-xs"
                onMouseDown={() => {
                  setText(v);
                  onSearch(v);
                  setFocused(false);
                }}
              >
                <Search size={12} />
                {v}
              </Button>
            ))
          ) : (
            <p className="p-3 text-xs text-muted-foreground">No matching salons or services.</p>
          )}
        </div>
      )}
    </form>
  );
}

// One salon shown as a card: photo, favorite toggle, name, live status, rating and starting price.
export function ShopCard({ shop, eager = false, compact = false, imagePlaceholder = false }) {
  const state = useStore();
  const now = useLiveNow();
  const { isFavorite, toggleFavorite, saving, needsLogin } = useFavorites([[shop.id]]);
  const saved = isFavorite(shop.id);
  const r = state ? rating(state, shop.id) : { count: 0, average: null };
  const services = shop.services.filter((x) => x.active);
  const prices = services
    .map((service) => service.price)
    .filter((price) => price !== null && price !== undefined && price !== "")
    .map(Number)
    .filter(Number.isFinite);
  const min = prices.length ? Math.min(...prices) : null;
  const matchingPrice = Number.isSafeInteger(shop.matchingStartingPricePaise)
    ? shop.matchingStartingPricePaise
    : null;
  const publishedPrice = Number.isSafeInteger(shop.startingPricePaise)
    ? shop.startingPricePaise
    : null;
  const displayedPrice = dataMode === "http" ? (matchingPrice ?? publishedPrice) : min;
  const priceLabel = matchingPrice !== null ? "Matching services from" : "Services from";
  const openInfo =
    dataMode === "http"
      ? {
          badge:
            shop.openState === "OPEN"
              ? "Open now"
              : shop.openState === "CLOSED"
                ? "Closed now"
                : "Hours unavailable",
          detail: "Business hours, not slot availability",
        }
      : shopOpenSummary(shop, now);

  if (compact) {
    const reviewCount = dataMode === "http" ? Number(shop.reputation?.votes ?? 0) : r.count;
    const reviewAverage = dataMode === "http" ? shop.reputation?.average : r.average;
    return (
      <article className="shop-card shop-card--compact">
        <Link
          className="shop-card--compact-photo"
          to={`/shops/${shop.id}`}
          aria-label={`View ${shop.name}`}
        >
          <Photo
            shop={shop}
            thumbnail
            eager={eager}
            sizes="(max-width: 480px) 112px, (max-width: 960px) 45vw, 380px"
          />
        </Link>
        <div className="shop-card--compact-info">
          <div className="shop-card--compact-title">
            <h3>
              <Link to={`/shops/${shop.id}`}>{shop.name}</Link>
            </h3>
            <button
              type="button"
              className={`favorite-btn ${saved ? "saved" : ""}`}
              disabled={saving}
              aria-pressed={saved}
              aria-label={
                needsLogin
                  ? `Sign in to save ${shop.name}`
                  : saved
                    ? `Remove ${shop.name} from saved`
                    : `Save ${shop.name}`
              }
              onClick={() => toggleFavorite(shop.id)}
            >
              <Heart size={17} />
            </button>
          </div>
          <p className="shop-card--compact-meta">
            {shop.area || shop.address || "Location unavailable"} ·{" "}
            {reviewCount > 0 && reviewAverage != null
              ? `${Number(reviewAverage).toFixed(1)} (${reviewCount})`
              : "Rating unavailable"}
          </p>
          {displayedPrice !== null && (
            <p className="shop-card--compact-meta">
              {priceLabel}{" "}
              {dataMode === "http" ? moneyExact(displayedPrice) : money(displayedPrice)}
            </p>
          )}
          <Link className="shop-card--compact-link" to={`/shops/${shop.id}`}>
            {dataMode === "http" ? "View services and prices" : "View salon"}{" "}
            <ArrowUpRight size={14} />
          </Link>
        </div>
      </article>
    );
  }

  return (
    <article className="shop-card">
      <div className="shop-photo">
        <Link to={`/shops/${shop.id}`} aria-label={`View ${shop.name}`} className="block h-full">
          <Photo
            shop={shop}
            thumbnail
            eager={eager}
            sizes="(max-width: 640px) calc(100vw - 32px), (max-width: 960px) 46vw, 390px"
          />
        </Link>
        {imagePlaceholder && <span className="home-image-placeholder-tag">Placeholder image</span>}
        <span className="type-tag">
          {shop.type === "BARBER_SHOP"
            ? "Barber shop"
            : shop.type === "GENTS"
              ? "Men’s salon"
              : shop.type === "LADIES"
                ? "Women’s salon"
                : "Unisex salon"}
        </span>
        <button
          type="button"
          className={`favorite-btn ${saved ? "saved" : ""}`}
          disabled={saving}
          aria-pressed={saved}
          aria-label={
            needsLogin
              ? `Sign in to save ${shop.name}`
              : saved
                ? `Remove ${shop.name} from saved`
                : `Save ${shop.name}`
          }
          onClick={(e) => {
            e.preventDefault();
            e.stopPropagation();
            toggleFavorite(shop.id);
          }}
        >
          <Heart size={15} />
        </button>
      </div>
      <div className="shop-content">
        <div className="shop-topline">
          <span className="flex items-center gap-1.5">
            <StatusBadge value={openInfo.badge} />
            <small className="text-[10px] text-muted-foreground">{openInfo.detail}</small>
          </span>
          {dataMode === "http" && (
            <span className="shop-rating">
              {shop.reputation?.votes === 0
                ? "New"
                : shop.reputation?.votes
                  ? shop.reputation.average + "/5 (" + shop.reputation.votes + ")"
                  : "Rating unavailable"}
            </span>
          )}
          {dataMode === "mock" && (
            <span className="shop-rating">
              <Star />
              {r.average ? r.average.toFixed(1) : "New"}
              <small>{r.count ? `(${r.count})` : "No reviews"}</small>
            </span>
          )}
        </div>
        <h3>
          <Link to={`/shops/${shop.id}`}>{shop.name}</Link>
        </h3>
        <p className="shop-area">
          <MapPin size={12} />
          {dataMode === "http" ? (
            shop.address || "Location unavailable"
          ) : (
            <>
              {shop.area}, {brand.city} ·{" "}
              <span className="tabular-nums">{shopDistance(shop)} km</span>
            </>
          )}
        </p>
        <div className="shop-categories">
          {[...new Set(services.map((x) => x.category))].slice(0, 3).map((c) => (
            <span key={c}>{c}</span>
          ))}
          {services.length > 0 && <span>{services.length} services</span>}
        </div>
        <div className="shop-footer">
          <span className="shop-price">
            {displayedPrice !== null ? priceLabel : "Service menu"}
            <strong className="tabular-nums">
              {displayedPrice !== null
                ? dataMode === "http"
                  ? moneyExact(displayedPrice)
                  : money(displayedPrice)
                : "View details"}
            </strong>
          </span>
          <div className="flex items-center gap-3">
            <Link to={`/shops/${shop.id}`} className="py-2">
              View <ArrowUpRight size={14} />
            </Link>
            {dataMode === "http" ? (
              <Button asChild size="sm">
                <Link to={buildBookingUrl(shop.slug || shop.id, "services")}>Book</Link>
              </Button>
            ) : (
              <Button asChild size="sm" className="min-h-[40px]">
                <Link to={buildBookingUrl(shop.id, "services")}>
                  {shop.operational === "PAUSED" ? "Hours" : "Book"}
                </Link>
              </Button>
            )}
          </div>
        </div>
      </div>
    </article>
  );
}

export function ServiceSearchField({ value, onSearch }) {
  const [text, setText] = useState(value);
  useEffect(() => setText(value), [value]);
  return (
    <form
      className="text-sm"
      onSubmit={(event) => {
        event.preventDefault();
        onSearch(text.trim() || undefined);
      }}
    >
      <label htmlFor="service-name-search">Search service names</label>
      <div className="mt-1 flex gap-2">
        <input
          id="service-name-search"
          className="w-full rounded-lg border border-stone-200 bg-white p-3"
          type="search"
          maxLength={80}
          value={text}
          placeholder="e.g. beard trim"
          onChange={(event) => setText(event.target.value)}
        />
        <Button type="submit" variant="outline">
          Apply
        </Button>
      </div>
    </form>
  );
}

const paiseToRupees = (value) => (value == null ? "" : (value / 100).toFixed(2));
const parseRupees = (value) => {
  const trimmed = value.trim();
  if (!trimmed) return undefined;
  if (!/^(?:0|[1-9]\d{0,9})(?:\.\d{1,2})?$/.test(trimmed)) return null;
  const [rupees, paise = ""] = trimmed.split(".");
  const amount = Number(rupees) * 100 + Number(paise.padEnd(2, "0"));
  return amount <= 999_999_999_999 ? amount : null;
};

export function PriceRangeField({ minPaise, maxPaise, onApply }) {
  const [minimum, setMinimum] = useState(paiseToRupees(minPaise));
  const [maximum, setMaximum] = useState(paiseToRupees(maxPaise));
  const [error, setError] = useState("");
  useEffect(() => setMinimum(paiseToRupees(minPaise)), [minPaise]);
  useEffect(() => setMaximum(paiseToRupees(maxPaise)), [maxPaise]);
  return (
    <form
      className="grid gap-2"
      onSubmit={(event) => {
        event.preventDefault();
        const min = parseRupees(minimum);
        const max = parseRupees(maximum);
        if (min === null || max === null || (min !== undefined && max !== undefined && min > max)) {
          setError("Enter valid rupee amounts; minimum must not exceed maximum.");
          return;
        }
        setError("");
        onApply(min, max);
      }}
    >
      <div className="grid grid-cols-2 gap-2">
        <label>
          Minimum price (₹)
          <input
            className="w-full rounded border p-2"
            type="text"
            inputMode="decimal"
            value={minimum}
            onChange={(event) => setMinimum(event.target.value)}
          />
        </label>
        <label>
          Maximum price (₹)
          <input
            className="w-full rounded border p-2"
            type="text"
            inputMode="decimal"
            value={maximum}
            onChange={(event) => setMaximum(event.target.value)}
          />
        </label>
      </div>
      {error && <p role="alert">{error}</p>}
      <div className="flex gap-2">
        <Button type="submit" variant="outline">
          Apply price
        </Button>
        <Button
          type="button"
          variant="ghost"
          onClick={() => {
            setMinimum("");
            setMaximum("");
            setError("");
            onApply(undefined, undefined);
          }}
        >
          Reset price
        </Button>
      </div>
    </form>
  );
}

// The connected catalogue exposes only controls supported by the public search contract.
export function PublicDiscovery() {
  const [searchParams, setSearchParams] = useSearchParams();
  const [filtersOpen, setFiltersOpen] = useState(false);
  const urlPaise = (key) => {
    const value = searchParams.get(key);
    if (!value || !/^\d+$/.test(value)) return undefined;
    const parsed = Number(value);
    return Number.isSafeInteger(parsed) && parsed <= 999_999_999_999 ? parsed : undefined;
  };
  const filters = {
    q: searchParams.get("q") || undefined,
    serviceQ: searchParams.get("serviceQ") || undefined,
    serviceCategory: Object.hasOwn(SERVICE_CATEGORY_LABELS, searchParams.get("serviceCategory"))
      ? searchParams.get("serviceCategory")
      : undefined,
    minPricePaise: urlPaise("minPricePaise"),
    maxPricePaise: urlPaise("maxPricePaise"),
    openNow: searchParams.get("openNow") === "true",
    area: searchParams.get("area") || undefined,
    city: searchParams.get("city") || undefined,
    type: searchParams.get("type") || undefined,
    rating: searchParams.get("rating") ? Number(searchParams.get("rating")) : undefined,
    amenity: searchParams.get("amenity") || undefined,
    sort: ["rating", "price-asc", "price-desc"].includes(searchParams.get("sort"))
      ? searchParams.get("sort")
      : undefined,
  };
  const saved = searchParams.get("saved") === "true";
  const change = (key, value) => {
    const next = new URLSearchParams(searchParams);
    if (value === undefined || value === "") next.delete(key);
    else next.set(key, String(value));
    next.delete("page");
    setSearchParams(next);
  };
  const changePrice = (min, max) => {
    const next = new URLSearchParams(searchParams);
    if (min === undefined) next.delete("minPricePaise");
    else next.set("minPricePaise", String(min));
    if (max === undefined) next.delete("maxPricePaise");
    else next.set("maxPricePaise", String(max));
    next.delete("page");
    setSearchParams(next);
  };
  const reset = () => {
    const next = new URLSearchParams(searchParams);
    [
      "area",
      "city",
      "q",
      "type",
      "rating",
      "amenity",
      "serviceQ",
      "serviceCategory",
      "minPricePaise",
      "maxPricePaise",
      "openNow",
      "sort",
      "saved",
      "page",
    ].forEach((key) => next.delete(key));
    setSearchParams(next);
  };
  const amenities = useQuery({
    queryKey: ["public-amenities"],
    queryFn: ({ signal }) => request("/amenities", { skipAuth: true, signal }),
    staleTime: 300000,
    retry: false,
  });
  const list = useInfiniteQuery({
    queryKey: ["shops", filters],
    initialPageParam: 0,
    queryFn: ({ pageParam, signal }) => api.list({ ...filters, page: pageParam }, signal),
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
    staleTime: 60000,
  });
  const fetched =
    list.data?.pages
      .flatMap((page) => page.items)
      .filter((shop, index, all) => all.findIndex((other) => other.id === shop.id) === index) ?? [];
  const { isFavorite } = useFavorites(fetched.map((shop) => [shop.id]));
  const results = saved ? fetched.filter((shop) => isFavorite(shop.id)) : fetched;
  const activeCount = [
    filters.area,
    filters.city,
    filters.type,
    filters.rating,
    filters.amenity,
    filters.serviceQ,
    filters.serviceCategory,
    filters.minPricePaise !== undefined,
    filters.maxPricePaise !== undefined,
    filters.openNow,
    saved,
  ].filter(Boolean).length;
  const selectedAmenity = Array.isArray(amenities.data)
    ? amenities.data.find((item) => item.code === filters.amenity)
    : null;

  return (
    <main className="container-page discovery-page">
      <header className="discovery-intro">
        <p className="eyebrow">Explore your neighbourhood</p>
        <h1>Find your next fresh look.</h1>
        <p>Explore local salons and discover grooming that fits your style.</p>
      </header>
      <div className="discovery-search-row">
        <div className="discovery-location">
          <MapPin size={16} />
          <span>{filters.city || brand.city}</span>
        </div>
        <SearchBar
          live
          initial={filters.q || ""}
          placeholder="Search salon names"
          onSearch={(value) => change("q", value.trim() || undefined)}
        />
      </div>
      <div className="discovery-service-controls mt-3 grid gap-3 sm:grid-cols-2">
        <ServiceSearchField
          value={filters.serviceQ || ""}
          onSearch={(value) => change("serviceQ", value)}
        />
        <label className="text-sm">
          Service category
          <select
            className="discovery-select mt-1 w-full border border-stone-200 bg-white p-3"
            value={filters.serviceCategory || ""}
            onChange={(event) => change("serviceCategory", event.target.value || undefined)}
          >
            <option value="">All categories</option>
            <option value="HAIR">Hair</option>
            <option value="BEARD">Beard</option>
            <option value="FACE">Face</option>
            <option value="KIDS">Kids</option>
            <option value="OTHER">Other</option>
          </select>
        </label>
      </div>
      <div className="discovery-controls">
        <Button
          type="button"
          variant="outline"
          aria-expanded={filtersOpen}
          aria-controls="discovery-inline-filters"
          onClick={() => setFiltersOpen((value) => !value)}
        >
          <SlidersHorizontal size={16} /> Filters{activeCount > 0 ? ` (${activeCount})` : ""}
        </Button>
        <label className="discovery-sort">
          Sort{" "}
          <select
            aria-label="Sort salons"
            value={filters.sort || "default"}
            onChange={(event) =>
              change("sort", event.target.value === "default" ? undefined : event.target.value)
            }
          >
            <option value="default">Recommended</option>
            <option value="rating">Top rated</option>
            <option value="price-asc">Price: low to high</option>
            <option value="price-desc">Price: high to low</option>
          </select>
        </label>
      </div>
      <section
        id="discovery-inline-filters"
        className="discovery-inline-filters"
        hidden={!filtersOpen}
        aria-label="Salon filters"
      >
        <div className="discovery-filter-grid">
          <label>
            City
            <input
              value={filters.city || ""}
              placeholder="City"
              onChange={(event) => change("city", event.target.value || undefined)}
            />
          </label>
          <label>
            Salon type
            <select
              value={filters.type || ""}
              onChange={(event) => change("type", event.target.value || undefined)}
            >
              <option value="">All types</option>
              <option value="BARBER_SHOP">Barber shop</option>
              <option value="GENTS">Men’s salon</option>
              <option value="LADIES">Women’s salon</option>
              <option value="UNISEX">Unisex salon</option>
            </select>
          </label>
          <label>
            Locality
            <input
              value={filters.area || ""}
              placeholder="All localities"
              onChange={(event) => change("area", event.target.value || undefined)}
            />
          </label>
          <label>
            Minimum rating
            <select
              value={filters.rating || ""}
              onChange={(event) =>
                change("rating", event.target.value ? Number(event.target.value) : undefined)
              }
            >
              <option value="">Any rating</option>
              {[1, 2, 3, 4, 5].map((value) => (
                <option key={value} value={value}>
                  {value}+ stars
                </option>
              ))}
            </select>
          </label>
          <label>
            Amenity
            <select
              value={filters.amenity || ""}
              disabled={amenities.isPending || amenities.isError || !amenities.data?.length}
              onChange={(event) => change("amenity", event.target.value || undefined)}
            >
              <option value="">All amenities</option>
              {(Array.isArray(amenities.data) ? amenities.data : [])
                .filter((item) => item.active)
                .map((item) => (
                  <option key={item.id} value={item.code}>
                    {item.name}
                  </option>
                ))}
            </select>
          </label>
        </div>
        <PriceRangeField
          minPaise={filters.minPricePaise}
          maxPaise={filters.maxPricePaise}
          onApply={changePrice}
        />
        <div className="discovery-filter-bottom">
          <label>
            <input
              type="checkbox"
              checked={filters.openNow}
              onChange={(event) => change("openNow", event.target.checked ? "true" : undefined)}
            />{" "}
            Open now (business hours)
          </label>
          <label>
            <input
              type="checkbox"
              checked={saved}
              onChange={(event) => change("saved", event.target.checked ? "true" : undefined)}
            />{" "}
            Saved salons from loaded results
          </label>
          <Button type="button" variant="link" onClick={reset}>
            Clear filters
          </Button>
        </div>
        {amenities.isPending && <p role="status">Loading amenities…</p>}
        {amenities.isError && (
          <p role="alert">
            Amenities unavailable.{" "}
            <Button type="button" variant="link" onClick={() => amenities.refetch()}>
              Retry
            </Button>
          </p>
        )}
        {Array.isArray(amenities.data) && amenities.data.length === 0 && (
          <p>No amenities listed.</p>
        )}
      </section>
      {activeCount > 0 && (
        <div className="discovery-active-filters" aria-label="Active filters">
          {[
            ["type", filters.type],
            ["q", filters.q && `Salon: ${filters.q}`],
            ["city", filters.city],
            ["area", filters.area],
            ["rating", filters.rating && `${filters.rating}+ stars`],
            ["amenity", selectedAmenity?.name || filters.amenity],
            ["serviceQ", filters.serviceQ && `Service: ${filters.serviceQ}`],
            ["serviceCategory", SERVICE_CATEGORY_LABELS[filters.serviceCategory]],
            [
              "minPricePaise",
              filters.minPricePaise !== undefined && `Min ${moneyExact(filters.minPricePaise)}`,
            ],
            [
              "maxPricePaise",
              filters.maxPricePaise !== undefined && `Max ${moneyExact(filters.maxPricePaise)}`,
            ],
            ["openNow", filters.openNow && "Open now"],
            ["saved", saved && "Saved"],
          ]
            .filter(([, value]) => value)
            .map(([key, value]) => (
              <Button
                type="button"
                key={key}
                variant="secondary"
                size="sm"
                onClick={() => change(key, undefined)}
              >
                {value}
                <X size={13} />
                <span className="sr-only">Clear {key}</span>
              </Button>
            ))}
        </div>
      )}
      <div className="discovery-results-head">
        <h2>Explore salons</h2>
        <p role="status">
          {list.isPending
            ? "Loading salons…"
            : list.isError
              ? "Salon results unavailable"
              : saved
                ? `${results.length} loaded saved salons`
                : `${list.data?.pages[0]?.totalElements ?? 0} salons`}
        </p>
      </div>
      {list.isPending ? (
        <div className="discovery-compact-grid" aria-busy="true">
          {[1, 2, 3].map((value) => (
            <div className="skeleton-card" key={value} />
          ))}
        </div>
      ) : list.isError ? (
        <ErrorState error={list.error} retry={() => void list.refetch()} />
      ) : results.length ? (
        <>
          <div className="discovery-compact-grid">
            {results.map((shop, index) => (
              <ShopCard key={shop.id} shop={shop} compact eager={index === 0} />
            ))}
          </div>
          {list.hasNextPage && (
            <div className="discovery-load-more">
              <Button
                type="button"
                variant="outline"
                disabled={list.isFetchingNextPage}
                onClick={() => void list.fetchNextPage()}
              >
                {list.isFetchingNextPage ? "Loading…" : "Load more salons"}
              </Button>
            </div>
          )}
        </>
      ) : (
        <Empty
          title="No salons match"
          description="Try another name or clear your filters."
          action={
            <Button type="button" variant="outline" onClick={reset}>
              Clear filters
            </Button>
          }
        />
      )}
    </main>
  );
}

// The demo catalogue retains richer mock-only discovery capabilities.
function MockDiscovery() {
  const nav = useNavigate();
  const [searchParams] = useSearchParams();
  const [filtersOpen, setFiltersOpen] = useState(false);
  const state = useStore();

  const filters = {
    q: searchParams.get("q") || undefined,
    area: searchParams.get("area") || undefined,
    type: searchParams.get("type") || undefined,
    category: searchParams.get("category") || undefined,
    maxPrice: searchParams.get("maxPrice") ? Number(searchParams.get("maxPrice")) : undefined,
    maxDistance: searchParams.get("maxDistance")
      ? Number(searchParams.get("maxDistance"))
      : undefined,
    rating: searchParams.get("rating") ? Number(searchParams.get("rating")) : undefined,
    open: searchParams.get("open") === "true" || undefined,
    saved: searchParams.get("saved") === "true" || undefined,
    sort: searchParams.get("sort") || undefined,
    ai: dataMode === "mock" ? searchParams.get("ai") || undefined : undefined,
  };

  const [aiInput, setAiInput] = useState(filters.ai || "");
  const [aiOpenMobile, setAiOpenMobile] = useState(
    () => Boolean(filters.ai) || (typeof window !== "undefined" ? window.innerWidth >= 768 : true),
  );
  useEffect(() => {
    setAiInput(filters.ai || "");
    if (filters.ai) setAiOpenMobile(true);
  }, [filters.ai]);

  const selectedAreas = filters.area
    ? filters.area
        .split(",")
        .map((a) => a.trim())
        .filter(Boolean)
    : [];

  const activeFilterCount = Object.entries(filters).filter(
    ([k, v]) => v && k !== "sort" && k !== "ai",
  ).length;

  const list = useInfiniteQuery({
    queryKey: ["shops", { ...filters, saved: undefined, ai: undefined }],
    initialPageParam: 0,
    queryFn: ({ pageParam, signal }) =>
      api.list({ ...filters, saved: undefined, ai: undefined, page: pageParam }, signal),
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
    enabled: !filters.ai,
    staleTime: 60000,
  });

  const aiPlan = useQuery({
    queryKey: ["ai-plan", filters.ai],
    queryFn: () => api.aiRecommend(filters.ai),
    enabled: !!filters.ai,
    staleTime: 30000,
  });

  const fetchedResults =
    list.data?.pages
      .flatMap((p) => p.items)
      .filter((v, i, a) => a.findIndex((x) => x.id === v.id) === i) ?? [];
  const {
    favorites,
    count = favorites.length,
    isFavorite,
  } = useFavorites(fetchedResults.map((shop) => [shop.id]));
  const results = filters.saved
    ? fetchedResults.filter((shop) => isFavorite(shop.id))
    : fetchedResults;
  const total = filters.saved ? results.length : (list.data?.pages[0]?.totalElements ?? 0);

  // Changes one filter and puts it in the URL, so the view can be shared or reloaded.
  const change = (key, value) => {
    nav(buildShopsUrl({ ...filters, [key]: value, page: 0 }));
  };

  const toggleArea = (areaName) => {
    const exists = selectedAreas.includes(areaName);
    const next = exists
      ? selectedAreas.filter((x) => x !== areaName)
      : [...selectedAreas, areaName];
    change("area", next.length ? next.join(",") : undefined);
  };

  if (dataMode === "http")
    return (
      <section className="container-page section">
        <h1>Explore salons</h1>
        <SearchBar live initial={filters.q || ""} onSearch={(q) => change("q", q || undefined)} />
        <div className="flex gap-3 my-4 flex-wrap">
          <select
            className="form-input"
            aria-label="Salon type"
            value={filters.type || ""}
            onChange={(e) => change("type", e.target.value || undefined)}
          >
            <option value="">All salon types</option>
            {["BARBER_SHOP", "GENTS", "LADIES", "UNISEX"].map((type) => (
              <option key={type}>{type}</option>
            ))}
          </select>
          <select
            className="form-input"
            aria-label="Locality"
            value={filters.area || ""}
            onChange={(e) => change("area", e.target.value || undefined)}
          >
            <option value="">All localities</option>
            {NEIGHBORHOODS.map((area) => (
              <option key={area}>{area}</option>
            ))}
          </select>
        </div>
        <div className="my-3 flex gap-3 flex-wrap">
          <label>
            Minimum stars{" "}
            <select
              value={filters.rating || ""}
              onChange={(e) => change("rating", e.target.value || undefined)}
            >
              <option value="">All salons</option>
              {[1, 2, 3, 4, 5].map((n) => (
                <option key={n}>{n}</option>
              ))}
            </select>
          </label>
          <label>
            <input
              type="checkbox"
              checked={filters.sort === "rating"}
              onChange={(e) => change("sort", e.target.checked ? "rating" : undefined)}
            />{" "}
            Top rated
          </label>
        </div>
        <Button
          variant="outline"
          aria-pressed={!!filters.saved}
          onClick={() => change("saved", filters.saved ? undefined : true)}
        >
          Saved salons
        </Button>
        {list.isPending ? (
          <p role="status" className="min-h-[60vh]">
            Loading salons...
          </p>
        ) : list.error ? (
          <ErrorState error={list.error} retry={() => void list.refetch()} />
        ) : (
          <>
            {results.length ? (
              <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-5">
                {results.map((shop, index) => (
                  <ShopCard key={shop.id} shop={shop} eager={index === 0} />
                ))}
              </div>
            ) : (
              <p>No salons found.</p>
            )}
            {list.hasNextPage && (
              <Button disabled={list.isFetchingNextPage} onClick={() => void list.fetchNextPage()}>
                Load more
              </Button>
            )}
          </>
        )}
        <p className="notice-box mt-5">
          Open a salon to view its service menu. Choose a salon to request an appointment.
        </p>
      </section>
    );

  const filterControls = (
    <>
      <div className="flex items-center justify-between">
        <h2 className="text-sm font-semibold">Filters</h2>
        <Button variant="link" size="sm" onClick={() => nav("/shops")}>
          Reset
        </Button>
      </div>
      <div className="filter-group">
        <h3>Neighborhood</h3>
        <select
          aria-label="Filter by area"
          value={selectedAreas.length === 1 ? selectedAreas[0] : ""}
          onChange={(e) => change("area", e.target.value || undefined)}
        >
          <option value="">{selectedAreas.length > 1 ? "Multiple selected" : "All areas"}</option>
          {NEIGHBORHOODS.map((x) => (
            <option key={x}>{x}</option>
          ))}
        </select>
      </div>
      <div className="filter-group">
        <h3>Salon type</h3>
        {[
          ["GENTS", "Men’s salon"],
          ["LADIES", "Women’s salon"],
          ["UNISEX", "Unisex salon"],
        ].map(([val, label]) => (
          <label key={val} className="filter-option">
            <input
              type="checkbox"
              checked={filters.type === val}
              onChange={(e) => change("type", e.target.checked ? val : undefined)}
            />
            {label}
          </label>
        ))}
      </div>
      <div className="filter-group">
        <h3>Service</h3>
        <select
          aria-label="Filter by service category"
          value={filters.category || ""}
          onChange={(e) => change("category", e.target.value || undefined)}
        >
          <option value="">All services</option>
          {[
            "Haircut",
            "Beard",
            "Hair color",
            "Facial",
            "Spa",
            "Bridal/Makeup",
            "Women's grooming",
          ].map((x) => (
            <option key={x}>{x}</option>
          ))}
        </select>
      </div>
      <div className="filter-group">
        <h3>Price per service</h3>
        <select
          aria-label="Maximum service price"
          value={filters.maxPrice || ""}
          onChange={(e) => change("maxPrice", e.target.value ? Number(e.target.value) : undefined)}
        >
          <option value="">Any price</option>
          {[250, 500, 1000, 2000].map((v) => (
            <option value={v} key={v}>
              Up to ₹{v}
            </option>
          ))}
        </select>
      </div>
      <div className="filter-group">
        <h3>Rating &amp; availability</h3>
        <label className="filter-option">
          <input
            type="checkbox"
            checked={!!filters.rating}
            onChange={(e) => change("rating", e.target.checked ? 4 : undefined)}
          />
          Rated 4 stars &amp; above
        </label>
        <label className="filter-option">
          <input
            type="checkbox"
            checked={!!filters.open}
            onChange={(e) => change("open", e.target.checked || undefined)}
          />
          Open now
        </label>
        <label className="filter-option">
          <input
            type="checkbox"
            checked={!!filters.saved}
            onChange={(e) => change("saved", e.target.checked || undefined)}
          />
          Saved salons ({count})
        </label>
      </div>
    </>
  );

  return (
    <>
      <div className="container-page page-top">
        <div className="breadcrumbs">
          <Link to="/">Home</Link>
          <ChevronRight size={12} />
          <span>Explore salons</span>
        </div>
        <div className="page-heading">
          <div>
            <div className="eyebrow">Find your next favorite</div>
            <h1>Salons in {brand.city}</h1>
            <p>A fresh cut, a little self-care, a time that works for you.</p>
          </div>
          <MapPin className="text-primary hidden md:block" size={28} />
        </div>
        <SearchBar live initial={filters.q || ""} onSearch={(q) => change("q", q || undefined)} />
        <div className="discovery-categories" aria-label="Grooming categories">
          {[
            ["Haircut", "haircut"],
            ["Beard", "beard"],
            ["Hair color", "color"],
            ["Facial", "facial"],
            ["Spa", "spa"],
          ].map(([label, icon]) => (
            <button
              type="button"
              key={label}
              aria-pressed={filters.category === label}
              onClick={() => change("category", filters.category === label ? undefined : label)}
            >
              <GroomingMark kind={icon} />
              <span>{label}</span>
            </button>
          ))}
        </div>
        <section className="ai-planner mt-3 sm:mt-4" aria-label="Smart occasion and day planner">
          <div className="ai-planner-head">
            <div className="flex items-center gap-2">
              <Sparkles size={15} className="text-primary shrink-0" />
              <h2 className="text-xs font-semibold m-0">
                Smart visit planner · filter to one specific day &amp; occasion
              </h2>
            </div>
            <button
              type="button"
              className="md:hidden text-xs font-semibold text-primary min-h-[36px] px-2"
              aria-expanded={aiOpenMobile}
              onClick={() => setAiOpenMobile((v) => !v)}
            >
              {aiOpenMobile ? "Hide" : "Plan visit"}
            </button>
            <span className="hidden md:inline text-[11px] text-muted-foreground">
              e.g. “Marriage today evening” shows only salons with open evening slots today
            </span>
          </div>
          {aiOpenMobile && (
            <>
              <form
                className="ai-planner-form"
                onSubmit={(e) => {
                  e.preventDefault();
                  const clean = aiInput.trim();
                  change("ai", clean || undefined);
                }}
              >
                <input
                  className="form-input"
                  aria-label="Describe your occasion and preferred day"
                  placeholder="Tell us your plan, e.g. I have to go to a marriage today evening…"
                  value={aiInput}
                  onChange={(e) => setAiInput(e.target.value)}
                />
                <div className="flex items-center gap-2 w-full sm:w-auto">
                  {filters.ai && (
                    <Button
                      type="button"
                      variant="outline"
                      className="min-h-[44px] flex-1 sm:flex-none"
                      onClick={() => {
                        setAiInput("");
                        change("ai", undefined);
                      }}
                    >
                      Clear
                    </Button>
                  )}
                  <Button
                    type="submit"
                    className="min-h-[44px] flex-1 sm:flex-none"
                    disabled={!aiInput.trim()}
                  >
                    <Sparkles size={14} />
                    Plan visit
                  </Button>
                </div>
              </form>
              <div className="ai-examples" role="group" aria-label="Example visit plans">
                {AI_EXAMPLES.map((example) => (
                  <button
                    key={example}
                    type="button"
                    className={`ai-example-btn ${filters.ai === example ? "active" : ""}`}
                    onClick={() => {
                      setAiInput(example);
                      change("ai", example);
                    }}
                  >
                    {example}
                  </button>
                ))}
              </div>
            </>
          )}
        </section>
      </div>
      <div className="container-page discovery-layout discovery-layout--inline">
        <main>
          <section className="discovery-mock-filters" aria-label="Salon filters">
            <Button
              type="button"
              variant="outline"
              aria-expanded={filtersOpen}
              aria-controls="mock-discovery-filter-panel"
              onClick={() => setFiltersOpen((value) => !value)}
            >
              <SlidersHorizontal size={16} /> Filters
              {activeFilterCount > 0 ? ` (${activeFilterCount})` : ""}
            </Button>
            <div id="mock-discovery-filter-panel" hidden={!filtersOpen}>
              {filterControls}
            </div>
          </section>
          {filters.ai ? (
            <div className="space-y-4">
              <div className="ai-intent-bar">
                <div>
                  <div className="text-xs font-semibold flex flex-wrap items-center gap-2">
                    <Sparkles size={14} className="text-primary" />
                    Showing day-only matches for “{filters.ai}”
                  </div>
                  {dataMode === "mock" && (
                    <p className="text-xs text-muted-foreground mt-1 m-0">
                      Demo suggestion: Studio 23 — Hair &amp; Co.
                    </p>
                  )}
                  {aiPlan.data?.intent && (
                    <p className="text-xs text-muted-foreground mt-1 m-0 tabular-nums">
                      Occasion: {aiPlan.data.intent.occasion} · Day only:{" "}
                      {aiPlan.data.intent.dayLabel} (
                      {formatDate(`${aiPlan.data.intent.targetDate}T12:00:00+05:30`)}) · Time:{" "}
                      {aiPlan.data.intent.windowLabel}
                    </p>
                  )}
                </div>
                <Button variant="outline" size="sm" onClick={() => change("ai", undefined)}>
                  Back to all salons
                </Button>
              </div>
              {aiPlan.isPending ? (
                <div className="shop-grid">
                  {[1, 2].map((n) => (
                    <div className="skeleton-card" key={n} />
                  ))}
                </div>
              ) : aiPlan.error ? (
                <ErrorState error={aiPlan.error} retry={() => void aiPlan.refetch()} />
              ) : aiPlan.data?.items?.length ? (
                <div className="ai-results-list">
                  {aiPlan.data.items.map((item) => {
                    const serviceIds = item.recommendedServices.map((sv) => sv.id).join(",");
                    const totalPrice = item.recommendedServices.reduce(
                      (sum, sv) => sum + sv.price,
                      0,
                    );
                    const totalMinutes = item.recommendedServices.reduce(
                      (sum, sv) => sum + sv.minutes,
                      0,
                    );
                    const shopRating = state
                      ? rating(state, item.shop.id)
                      : { count: 0, average: null };
                    return (
                      <article className="ai-plan-card" key={item.shop.id}>
                        <div className="ai-plan-media">
                          <Link to={`/shops/${item.shop.id}`} className="block h-full">
                            <Photo shop={item.shop} />
                          </Link>
                        </div>
                        <div className="ai-plan-body">
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <div className="text-xs text-muted-foreground flex items-center gap-2">
                              <span className="font-semibold text-foreground">
                                {item.shop.area}, {brand.city}
                              </span>
                              <span>·</span>
                              <span className="tabular-nums">{shopDistance(item.shop)} km</span>
                              <span>·</span>
                              <span className="inline-flex items-center gap-1 tabular-nums">
                                <Star size={11} className="text-warning fill-current" />
                                {shopRating.average ? shopRating.average.toFixed(1) : "New"}
                              </span>
                            </div>
                            <span className="text-xs font-semibold text-primary tabular-nums">
                              {item.totalMatchingSlots}{" "}
                              {item.totalMatchingSlots === 1 ? "slot" : "slots"} on{" "}
                              {formatDate(`${item.targetDate}T12:00:00+05:30`)}
                            </span>
                          </div>
                          <h3 className="text-lg font-semibold mt-1 mb-1">
                            <Link to={`/shops/${item.shop.id}`}>{item.shop.name}</Link>
                          </h3>
                          <p className="text-xs text-muted-foreground mb-3">{item.reason}</p>
                          <div className="ai-plan-services">
                            <span>
                              Suggested:{" "}
                              <strong>
                                {item.recommendedServices.map((sv) => sv.name).join(" + ")}
                              </strong>
                            </span>
                            <span className="tabular-nums font-semibold">
                              {totalMinutes} min · {money(totalPrice)}
                            </span>
                          </div>
                          <div className="mt-3">
                            <div className="text-[11px] font-semibold text-muted-foreground mb-2">
                              Available times on {formatDate(`${item.targetDate}T12:00:00+05:30`)}:
                            </div>
                            <div className="ai-slot-list">
                              {item.matchingSlots.map((slot) => (
                                <Button key={slot.startAt} asChild variant="outline" size="sm">
                                  <Link
                                    to={buildBookingUrl(item.shop.id, "slot", {
                                      services: serviceIds,
                                      date: item.targetDate,
                                      start: slot.startAt,
                                    })}
                                  >
                                    {formatTime(slot.startAt)}
                                  </Link>
                                </Button>
                              ))}
                              <Button asChild variant="link" size="sm">
                                <Link
                                  to={buildBookingUrl(item.shop.id, "slot", {
                                    services: serviceIds,
                                    date: item.targetDate,
                                  })}
                                >
                                  See all for this day <ArrowRight size={13} />
                                </Link>
                              </Button>
                            </div>
                          </div>
                        </div>
                      </article>
                    );
                  })}
                </div>
              ) : (
                <Empty
                  title="No open slots match that day and time"
                  description="All matching salons are already booked or closed for that time window. Try checking tomorrow or view all salons."
                  action={
                    <div className="flex flex-col items-center gap-3">
                      {dataMode === "mock" && (
                        <p className="text-sm font-semibold text-foreground m-0">
                          Studio 23 — Hair &amp; Co.
                        </p>
                      )}
                      <div className="flex flex-wrap justify-center gap-2">
                        <Button
                          variant="outline"
                          onClick={() => {
                            const nextPrompt = `${aiPlan.data?.intent?.occasion || "Haircut"} tomorrow`;
                            setAiInput(nextPrompt);
                            change("ai", nextPrompt);
                          }}
                        >
                          Try tomorrow
                        </Button>
                        <Button onClick={() => change("ai", undefined)}>View all salons</Button>
                      </div>
                    </div>
                  }
                />
              )}
            </div>
          ) : (
            <>
              <div className="discovery-filter-sliders">
                <div className="distance-slider-box">
                  <div className="flex items-center justify-between gap-2 text-xs">
                    <span className="font-semibold flex items-center gap-1.5">
                      <Navigation size={12} className="text-primary" />
                      Distance slider
                    </span>
                    <strong className="tabular-nums text-primary">
                      {filters.maxDistance
                        ? `Within ${filters.maxDistance} km`
                        : "Any (up to 10 km)"}
                    </strong>
                  </div>
                  <input
                    type="range"
                    min={1}
                    max={10}
                    step={0.5}
                    value={filters.maxDistance ?? 10}
                    aria-label="Maximum distance in kilometers"
                    onChange={(e) => {
                      const val = Number(e.target.value);
                      change("maxDistance", val >= 10 ? undefined : val);
                    }}
                  />
                  <div className="flex justify-between text-[10px] text-muted-foreground tabular-nums">
                    <span>1 km</span>
                    <span>5 km</span>
                    <span>10+ km</span>
                  </div>
                </div>
                <div className="neighborhood-slider-box">
                  <div className="flex items-center justify-between gap-2 text-xs mb-2">
                    <span className="font-semibold flex items-center gap-1.5">
                      <MapPin size={12} className="text-primary" />
                      Neighborhood filter
                    </span>
                    {selectedAreas.length > 0 && (
                      <button
                        type="button"
                        className="text-[11px] font-semibold text-primary hover:underline"
                        onClick={() => change("area", undefined)}
                      >
                        Reset ({selectedAreas.length})
                      </button>
                    )}
                  </div>
                  <div
                    className="neighborhood-slider"
                    role="group"
                    aria-label="Filter by neighborhood"
                  >
                    <Button
                      type="button"
                      size="sm"
                      variant={!selectedAreas.length ? "default" : "outline"}
                      onClick={() => change("area", undefined)}
                    >
                      All areas
                    </Button>
                    {NEIGHBORHOODS.map((areaName) => {
                      const active = selectedAreas.includes(areaName);
                      return (
                        <Button
                          key={areaName}
                          type="button"
                          size="sm"
                          variant={active ? "default" : "outline"}
                          aria-pressed={active}
                          onClick={() => toggleArea(areaName)}
                        >
                          {areaName}
                        </Button>
                      );
                    })}
                  </div>
                </div>
              </div>
              <div className="discovery-toolbar">
                <span className="tabular-nums">
                  {list.isPending ? "…" : total} salons to explore
                </span>
                <div className="flex gap-2">
                  <select
                    aria-label="Sort salons"
                    value={filters.sort || "recommended"}
                    onChange={(e) => change("sort", e.target.value)}
                  >
                    <option value="recommended">Recommended</option>
                    <option value="distance">Nearest first</option>
                    <option value="rating">Top rated</option>
                    <option value="price-low">Price: low to high</option>
                    <option value="price-high">Price: high to low</option>
                  </select>
                </div>
              </div>
              <div className="filter-chips">
                {Object.entries(filters)
                  .filter(([k, v]) => v && k !== "sort" && k !== "ai")
                  .map(([k, v]) => (
                    <Button
                      key={k}
                      variant="secondary"
                      size="sm"
                      onClick={() => change(k, undefined)}
                    >
                      {k === "maxPrice"
                        ? `Under ₹${v}`
                        : k === "maxDistance"
                          ? `Within ${v} km`
                          : k === "open"
                            ? "Open now"
                            : k === "saved"
                              ? "Saved salons"
                              : k === "rating"
                                ? `${v}+ stars`
                                : String(v)}
                      <X size={12} />
                    </Button>
                  ))}
              </div>
              {list.isPending ? (
                <div className="shop-grid">
                  {[1, 2, 3].map((n) => (
                    <div className="skeleton-card" key={n} />
                  ))}
                </div>
              ) : list.error ? (
                <ErrorState error={list.error} retry={() => void list.refetch()} />
              ) : results.length ? (
                <>
                  <div className="discovery-compact-grid">
                    {results.map((shop, i) => (
                      <ShopCard key={shop.id} shop={shop} compact eager={i === 0} />
                    ))}
                  </div>
                  <div className="text-center mt-8">
                    {list.hasNextPage && !filters.saved ? (
                      <Button
                        variant="outline"
                        disabled={list.isFetchingNextPage}
                        onClick={() => void list.fetchNextPage()}
                      >
                        {list.isFetchingNextPage ? "Loading…" : "Load more salons"}
                      </Button>
                    ) : (
                      <p className="text-xs text-muted-foreground">
                        You’ve explored all {total} matching salons.
                      </p>
                    )}
                  </div>
                </>
              ) : (
                <Empty
                  title="No salons match just yet"
                  description="Try increasing your distance radius, selecting another area, or clearing filters."
                  action={
                    <Button variant="outline" onClick={() => nav("/shops")}>
                      Clear all filters
                    </Button>
                  }
                />
              )}
            </>
          )}
        </main>
      </div>
    </>
  );
}

export function Discovery() {
  return dataMode === "http" ? <PublicDiscovery /> : <MockDiscovery />;
}

const detailSections = [
  { id: "overview", label: "Overview" },
  { id: "services", label: "Services" },
  { id: "team", label: "Team" },
  { id: "reviews", label: "Reviews" },
  { id: "about", label: "About & hours" },
];

// One salon's page: interactive gallery, services, earliest slot finder, team, hours and reviews.
function MockShopDetail({ id: propId }) {
  const params = useParams();
  const id = propId ?? params.shopId;
  const state = useStore();
  const now = useLiveNow();
  const { isFavorite, toggleFavorite, saving, needsLogin } = useFavorites([[id]]);

  const [selected, setSelected] = useState([]);
  const [categoryFilter, setCategoryFilter] = useState("All");
  const [activeTab, setActiveTab] = useState("overview");
  const [gallery, setGallery] = useState(false);
  const [photo, setPhoto] = useState(0);

  // Fallback query for HTTP mode where global mock store is not populated.
  const client = useQueryClient();
  const remoteShop = useQuery({
    queryKey: ["shop", id],
    queryFn: ({ signal }) => api.shop(id, signal),
    enabled: dataMode === "http" && !!id,
    staleTime: 60000,
  });
  const media = useQuery({
    queryKey: ["public-media", id],
    enabled: dataMode === "http" && !!remoteShop.data,
    queryFn: ({ signal }) =>
      request("/shops/" + encodeURIComponent(id) + "/media", { skipAuth: true, signal }),
    staleTime: 120000,
    select: (rows) => {
      if (!Array.isArray(rows)) throw Error("Invalid gallery");
      return rows;
    },
    retry: false,
  });

  // Scroll-spy tracking so the active section underline updates dynamically as the visitor scrolls.
  useEffect(() => {
    if (typeof IntersectionObserver === "undefined") return undefined;
    const elements = detailSections.map((sec) => document.getElementById(sec.id)).filter(Boolean);
    if (!elements.length) return undefined;

    const observer = new IntersectionObserver(
      (entries) => {
        const visible = entries
          .filter((entry) => entry.isIntersecting)
          .sort((a, b) => a.boundingClientRect.top - b.boundingClientRect.top);
        if (visible[0]?.target?.id) {
          setActiveTab(visible[0].target.id);
        }
      },
      { rootMargin: "-20% 0px -60% 0px", threshold: 0.05 },
    );

    elements.forEach((el) => observer.observe(el));
    return () => observer.disconnect();
  }, [id, state]);

  const shop =
    dataMode === "http"
      ? remoteShop.data
      : state
        ? state.shops.find(
            (x) =>
              x.id === Number(id) && x.approval === "APPROVED" && x.operational !== "SUSPENDED",
          )
        : null;

  if (dataMode === "http" && remoteShop.isPending) {
    // Only reuse a fresh public listing while the authoritative detail request is in flight.
    const cached = client
      .getQueryCache()
      .findAll({ queryKey: ["shops"], stale: false })
      .flatMap((q) => q.state.data?.pages ?? [])
      .flatMap((page) => page.items ?? [])
      .find((item) => item.slug === id && Object.keys(item.cover ?? {}).length);
    return (
      <section className="container-page section" aria-busy="true">
        <Link to="/shops">Explore salons</Link>
        <div className="two-col mt-5">
          <div className="h-64 rounded overflow-hidden bg-muted">
            {cached && (
              <Photo
                eager
                shop={cached}
                sizes="(max-width: 900px) calc(100vw - 32px), 606px"
                className="h-full w-full object-cover"
              />
            )}
          </div>
          <div className="h-64 rounded bg-muted" />
        </div>
      </section>
    );
  }

  if (remoteShop.isError && remoteShop.error.status !== 404)
    return <ErrorState error={remoteShop.error} retry={() => void remoteShop.refetch()} />;
  if (!shop) {
    return (
      <div className="container-page section">
        <Empty
          title="Salon unavailable"
          description="This salon isn’t currently listed."
          action={
            <Button asChild>
              <Link to="/shops">Explore salons</Link>
            </Button>
          }
        />
      </div>
    );
  }

  if (dataMode === "http")
    return (
      <section className="container-page section">
        <Link to="/shops">Explore salons</Link>
        <div className="two-col mt-5">
          <div className="h-64 rounded overflow-hidden">
            <Photo
              eager
              sizes="(max-width: 900px) calc(100vw - 32px), 606px"
              className="h-full w-full object-cover"
              shop={{
                ...shop,
                cover: Object.keys(shop.cover ?? {}).length
                  ? shop.cover
                  : media.data?.find((m) => m.kind === "COVER")?.sources,
                coverDelivery:
                  shop.coverDelivery ?? media.data?.find((m) => m.kind === "COVER")?.delivery,
              }}
            />
          </div>
          <div>
            <h1>{shop.name}</h1>
            <button
              className="p-3 underline"
              disabled={saving}
              aria-pressed={isFavorite(shop.slug || id)}
              onClick={() => toggleFavorite(shop.slug || id)}
            >
              {needsLogin
                ? "Sign in to save salon"
                : isFavorite(shop.slug || id)
                  ? "Remove saved salon"
                  : "Save salon"}
            </button>
            <a href="#service-menu" className="inline-block py-3 font-bold underline">
              Choose services
            </a>
            <p>{shop.description}</p>
            <p>{shop.address || "Address unavailable"}</p>
            {shop.phone && <p>{shop.phone}</p>}
            <h2 className="data-title mt-5">Opening hours</h2>
            {shop.businessHours?.length ? (
              shop.businessHours
                .filter((day) => day?.dayOfWeek)
                .map((day) => (
                  <p key={day.dayOfWeek}>
                    {["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"][day.dayOfWeek - 1]}{" "}
                    {day.closed
                      ? "Closed"
                      : day.intervals
                          ?.map((i) => [i.startTime, i.endTime].join(" - "))
                          .join(", ") || "Unavailable"}
                  </p>
                ))
            ) : (
              <p>Hours unavailable</p>
            )}
            <Link
              className="inline-block rounded-xl bg-primary text-primary-foreground hover:bg-primary-hover px-5 py-3"
              to={buildBookingUrl(shop.slug || id, "services")}
            >
              Book appointment
            </Link>
          </div>
        </div>
        {media.isError ? (
          <p role="alert">
            Photos temporarily unavailable.{" "}
            <button onClick={() => media.refetch()}>Retry photos</button>
          </p>
        ) : media.isPending ? (
          <p>Loading photos…</p>
        ) : (
          !media.data?.some((x) => x.kind === "GALLERY") && <p>No gallery photos yet.</p>
        )}
        <PublishedReviews key={id} slug={shop.slug || id} />
        <Directory slug={shop.slug || id} media={media.data ?? []} />
      </section>
    );
  const galleryShop = withGallery(shop);
  const galleryPhotos = galleryShop.gallery;
  const activePhotoIndex = photo % galleryPhotos.length;
  const secondPhotoIndex = (activePhotoIndex + 1) % galleryPhotos.length;

  const services = shop.services.filter((x) => x.active);
  const team = state?.staff.filter((x) => String(x.shopId) === String(id) && x.active) ?? [];
  const serviceCategories = [...new Set(services.map((x) => x.category))];
  const visibleServices =
    categoryFilter === "All" ? services : services.filter((x) => x.category === categoryFilter);
  const chosen = services.filter((x) => selected.includes(x.id));
  const numericId = Number(id);
  const r = state
    ? rating(state, Number.isFinite(numericId) ? numericId : id)
    : { count: 0, average: null };
  const openInfo =
    dataMode === "http" && !shop.hours
      ? { badge: "Hours unavailable", detail: "" }
      : shopOpenSummary(shop, now);
  const saved = isFavorite(id);

  const eligible = state
    ? state.staff.filter(
        (x) =>
          String(x.shopId) === String(id) &&
          x.active &&
          selected.every((v) => x.serviceIds.includes(v)),
      )
    : [];

  // Live lookup of the earliest open slot for the chosen services (or the salon's first active service).
  const probeServiceIds = selected.length ? selected : services[0] ? [services[0].id] : [];
  const nextSlot = (() => {
    if (!state || shop.operational !== "ACTIVE" || !probeServiceIds.length) return null;
    for (let offset = 0; offset < Math.min(shop.window, 5); offset += 1) {
      const day = nextDate(offset);
      const daySlots = availability(state, id, probeServiceIds, day, null, now);
      if (daySlots.length) {
        return {
          day,
          label: offset === 0 ? "Today" : offset === 1 ? "Tomorrow" : day,
          slot: daySlots[0],
        };
      }
    }
    return null;
  })();

  const toggle = (v) => setSelected((a) => (a.includes(v) ? a.filter((x) => x !== v) : [...a, v]));

  return (
    <div className="container-page page-top mock-salon-detail">
      <div className="breadcrumbs">
        <Link to="/">Home</Link>
        <ChevronRight size={12} />
        <Link to="/shops">Salons</Link>
        <ChevronRight size={12} />
        {shop.name}
      </div>
      <div className="detail-cover">
        <Photo shop={galleryShop} index={activePhotoIndex} eager />
        {galleryPhotos.length > 1 && (
          <button
            type="button"
            className="h-full w-full p-0 border-0 bg-transparent overflow-hidden"
            aria-label="Preview next salon photo"
            onClick={() => setPhoto(secondPhotoIndex)}
          >
            <Photo shop={galleryShop} index={secondPhotoIndex} />
          </button>
        )}
        <Button variant="secondary" className="gallery-action" onClick={() => setGallery(true)}>
          View all photos ({galleryPhotos.length}) <Plus />
        </Button>
      </div>
      {galleryPhotos.length > 1 && (
        <div className="detail-thumbs" aria-label="Salon photo selector">
          {galleryPhotos.map((_, idx) => (
            <button
              key={idx}
              type="button"
              className={`detail-thumb ${idx === activePhotoIndex ? "active" : ""}`}
              aria-label={`Show salon photo ${idx + 1}`}
              onClick={() => setPhoto(idx)}
            >
              <Photo shop={galleryShop} index={idx} />
            </button>
          ))}
        </div>
      )}
      <div className="detail-header">
        <div>
          <StatusBadge value={shop.type} />
          <h1>{shop.name}</h1>
          <div className="detail-meta">
            <span className="flex items-center gap-1">
              <MapPin size={14} />
              {shop.address}
            </span>
            <span className="flex items-center gap-1">
              <Star size={14} />
              {r.average?.toFixed(1) ?? "New"} · {r.count} reviews
            </span>
            <span className="flex items-center gap-2">
              <StatusBadge value={openInfo.badge} />
              <span className="text-xs text-muted-foreground">{openInfo.detail}</span>
            </span>
          </div>
        </div>
        <div className="flex items-center gap-2 w-full md:w-auto">
          <Button
            type="button"
            variant={saved ? "default" : "outline"}
            className="min-h-[44px]"
            onClick={() => toggleFavorite(id)}
          >
            <Heart size={15} />
            {saved ? "Saved" : "Save"}
          </Button>
          <Button
            asChild
            className="min-h-[44px] flex-1 md:flex-none"
            disabled={shop.operational !== "ACTIVE"}
          >
            <Link to={buildBookingUrl(id, "services", { services: selected.join(",") })}>
              Choose services <ArrowRight />
            </Link>
          </Button>
        </div>
      </div>
      <nav className="detail-tabs" aria-label="Salon sections">
        {detailSections.map((sec) => (
          <a
            key={sec.id}
            href={`#${sec.id}`}
            className={activeTab === sec.id ? "tab-active" : ""}
            onClick={() => setActiveTab(sec.id)}
          >
            {sec.label}
          </a>
        ))}
      </nav>
      <div className="detail-body">
        <main>
          <section className="detail-section" id="overview">
            <h2>A little about us</h2>
            <p>{shop.description}</p>
          </section>
          <section className="detail-section" id="services">
            <div className="flex flex-wrap items-center justify-between gap-3 mb-4">
              <h2 className="mb-0">Make time for you</h2>
              {serviceCategories.length > 1 && (
                <div className="tabs-row mb-0">
                  {["All", ...serviceCategories].map((cat) => (
                    <Button
                      key={cat}
                      type="button"
                      size="sm"
                      variant={categoryFilter === cat ? "default" : "outline"}
                      onClick={() => setCategoryFilter(cat)}
                    >
                      {cat}
                    </Button>
                  ))}
                </div>
              )}
            </div>
            <div className="service-list">
              {visibleServices.length ? (
                visibleServices.map((v) => (
                  <div
                    key={v.id}
                    className={`service-row ${selected.includes(v.id) ? "selected" : ""}`}
                  >
                    <div>
                      <h3>{v.name}</h3>
                      <p>
                        {v.minutes} min · {v.category}
                      </p>
                      <p className="service-description">{v.description}</p>
                    </div>
                    <div className="flex items-center gap-4">
                      <span className="service-price">{money(v.price)}</span>
                      <Button
                        variant={selected.includes(v.id) ? "default" : "outline"}
                        size="icon"
                        className="min-h-[44px] min-w-[44px]"
                        aria-label={`${selected.includes(v.id) ? "Remove" : "Add"} ${v.name}`}
                        onClick={() => toggle(v.id)}
                      >
                        {selected.includes(v.id) ? <Check /> : <Plus />}
                      </Button>
                    </div>
                  </div>
                ))
              ) : (
                <Empty
                  title="No services published"
                  description="This salon hasn’t added services in this category yet."
                />
              )}
            </div>
            {chosen.length > 0 && (
              <div className="mobile-inline-book" aria-label="Selected services summary">
                <div>
                  <strong className="block text-sm font-semibold">
                    {chosen.length} {chosen.length === 1 ? "service" : "services"} ·{" "}
                    <span className="tabular-nums">
                      {money(chosen.reduce((a, v) => a + v.price, 0))}
                    </span>
                  </strong>
                  <span className="text-xs text-muted-foreground tabular-nums">
                    {chosen.reduce((a, v) => a + v.minutes, 0)} min · Pay at shop
                  </span>
                </div>
                <Button
                  asChild
                  className="min-h-[44px] shrink-0"
                  disabled={shop.operational !== "ACTIVE" || (state ? !eligible.length : false)}
                >
                  <Link to={buildBookingUrl(id, "services", { services: selected.join(",") })}>
                    {shop.operational === "PAUSED" ? "Paused" : "Continue"}
                    <ArrowRight />
                  </Link>
                </Button>
              </div>
            )}
          </section>
          <section className="detail-section" id="team">
            <h2>Meet the team</h2>
            {team.length ? (
              <div className="team-grid">
                {team.map((st) => (
                  <div key={st.id} className="team-person">
                    <div className="initials">
                      {st.name
                        .split(" ")
                        .map((x) => x[0])
                        .join("")}
                    </div>
                    <div>
                      <h3 className="text-sm font-semibold">{st.name}</h3>
                      <p>{st.serviceIds.length} service skills</p>
                      <Button asChild variant="link" size="sm">
                        <Link
                          to={buildBookingUrl(id, "services", {
                            staff: st.id,
                            services: selected.join(","),
                          })}
                        >
                          Select stylist
                        </Link>
                      </Button>
                    </div>
                  </div>
                ))}
              </div>
            ) : (
              <p className="team-empty-state" role="status">
                No team profiles are listed by this salon yet. Check available services and times
                when booking.
              </p>
            )}
          </section>
          <ShopReviews shopId={Number(id)} shopName={shop.name} />
          <section className="detail-section" id="about">
            <h2>About &amp; hours</h2>
            <p>{shop.address}</p>
            <a
              className="text-primary text-xs inline-flex gap-1 my-3"
              href={`https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(shop.address)}`}
              target="_blank"
              rel="noreferrer"
            >
              Get directions <ArrowUpRight size={13} />
            </a>
            {["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"].map(
              (day, i) => {
                const n = (i + 1) % 7;
                const today = n === weekday(indiaDate());
                return (
                  <div className={`summary-line${today ? " font-semibold" : ""}`} key={day}>
                    <span>
                      {day}
                      {today ? " · today" : ""}
                    </span>
                    <span>{describeDay((shop.hours ?? defaultWeek(shop.start, shop.end))[n])}</span>
                  </div>
                );
              },
            )}
            {shop.phone && (
              <div className="summary-line">
                <span>Salon contact</span>
                <span>{shop.phone}</span>
              </div>
            )}
            <div className="notice-box mt-4">
              Pay at the shop. No online payment is collected. Reschedule once at least 3 hours
              ahead.
            </div>
          </section>
        </main>
        <aside className="booking-summary">
          <div className="flex items-center justify-between gap-2 mb-3">
            <h2 className="mb-0">Your next appointment</h2>
            {chosen.length > 0 && (
              <Button variant="link" size="sm" onClick={() => setSelected([])}>
                Clear
              </Button>
            )}
          </div>
          {nextSlot && (
            <div className="notice-box mb-4 flex items-center justify-between gap-2">
              <div>
                <span className="flex items-center gap-1.5 font-semibold text-foreground text-[11px]">
                  <CalendarClock size={13} className="text-primary" />
                  Next open: {nextSlot.label}, {formatTime(nextSlot.slot.startAt)}
                </span>
              </div>
              <Button asChild size="sm" variant="outline">
                <Link
                  to={buildBookingUrl(id, "services", {
                    services: probeServiceIds.join(","),
                    date: nextSlot.day,
                    start: nextSlot.slot.startAt,
                  })}
                >
                  Pick
                </Link>
              </Button>
            </div>
          )}
          <p className="text-xs text-muted-foreground mb-4">
            {chosen.length
              ? "A little time, just for you."
              : "Choose one or more services to begin."}
          </p>
          {chosen.map((v) => (
            <div className="summary-line" key={v.id}>
              <span>{v.name}</span>
              <span>{money(v.price)}</span>
            </div>
          ))}
          <div className="summary-line">
            <span>Duration</span>
            <span>{chosen.reduce((a, v) => a + v.minutes, 0)} min</span>
          </div>
          <div className="summary-line summary-total">
            <span>Total</span>
            <span>{money(chosen.reduce((a, v) => a + v.price, 0))}</span>
          </div>
          {selected.length > 0 && state && !eligible.length && (
            <p className="text-xs text-destructive my-3">
              No single stylist offers all these services. Please adjust your selection.
            </p>
          )}
          <Button
            asChild
            className="w-full mt-5"
            disabled={shop.operational !== "ACTIVE" || (state ? !eligible.length : false)}
          >
            <Link to={buildBookingUrl(id, "services", { services: selected.join(",") })}>
              {shop.operational === "PAUSED" ? "Bookings paused" : "Continue to booking"}
              <ArrowRight />
            </Link>
          </Button>
          <div className="summary-note">
            <Clock size={14} />
            <span>
              Pay at shop · No payment details needed
              <br />
              Appointments in India Standard Time
            </span>
          </div>
        </aside>
      </div>
      <div className="salon-mobile-book">
        {shop.operational === "ACTIVE" ? (
          <Button asChild>
            <Link to={buildBookingUrl(id, "services", { services: selected.join(",") })}>
              Book appointment
            </Link>
          </Button>
        ) : (
          <Button disabled>Book appointment</Button>
        )}
      </div>
      <Modal
        title={`${shop.name} gallery`}
        description="Salon photos."
        open={gallery}
        onClose={() => setGallery(false)}
      >
        <Photo key={activePhotoIndex} shop={galleryShop} index={activePhotoIndex} />
        <div className="detail-thumbs mt-2">
          {galleryPhotos.map((_, idx) => (
            <button
              key={idx}
              type="button"
              className={`detail-thumb ${idx === activePhotoIndex ? "active" : ""}`}
              aria-label={`View gallery photo ${idx + 1}`}
              onClick={() => setPhoto(idx)}
            >
              <Photo shop={galleryShop} index={idx} />
            </button>
          ))}
        </div>
        <div className="flex justify-between items-center mt-2">
          <Button
            variant="outline"
            onClick={() => setPhoto((n) => (n + galleryPhotos.length - 1) % galleryPhotos.length)}
          >
            Previous
          </Button>
          <span className="text-xs">
            {activePhotoIndex + 1} / {galleryPhotos.length}
          </span>
          <Button variant="outline" onClick={() => setPhoto((n) => (n + 1) % galleryPhotos.length)}>
            Next
          </Button>
        </div>
      </Modal>
    </div>
  );
}

export function ShopDetail({ id: propId }) {
  const params = useParams();
  const id = propId ?? params.shopId;
  return dataMode === "http" ? <PublicShopDetail id={id} /> : <MockShopDetail id={id} />;
}
