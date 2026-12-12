// Customer review submission and rating breakdown component for barber shops.

import { useState } from "react";
import { Link } from "react-router-dom";
import { Star } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Empty, Field } from "@/components/shared/ui";
import { useCommand, useStore } from "@/lib/api/hooks";
import { currentUser, rating } from "@/mocks/engine";
import { formatDate } from "@/config/brand";

const ratingLabels = {
  5: "Excellent",
  4: "Very good",
  3: "Good",
  2: "Fair",
  1: "Needs work",
};

// Reusable interactive star selector for review forms.
export function StarPicker({ value, onChange }) {
  const [hover, setHover] = useState(0);
  const display = hover || value;

  return (
    <div className="flex flex-wrap items-center gap-3">
      <div className="star-picker" role="radiogroup" aria-label="Choose a star rating">
        {[1, 2, 3, 4, 5].map((n) => (
          <button
            key={n}
            type="button"
            role="radio"
            aria-checked={value === n}
            aria-label={`${n} ${n === 1 ? "star" : "stars"}`}
            className={`star-pick-btn ${n <= display ? "active" : ""}`}
            onMouseEnter={() => setHover(n)}
            onMouseLeave={() => setHover(0)}
            onClick={() => onChange(n)}
          >
            <Star size={18} />
          </button>
        ))}
      </div>
      <span className="text-xs text-muted-foreground tabular-nums">
        {display} / 5 · {ratingLabels[display]}
      </span>
    </div>
  );
}

// Complete rating breakdown, filterable reviews list, and verified-visit review form for one shop.
export function ShopReviews({ shopId, shopName }) {
  const state = useStore();
  const cmd = useCommand();

  const [starFilter, setStarFilter] = useState(0);
  const [stars, setStars] = useState(5);
  const [text, setText] = useState("");
  const [chosenBookingId, setChosenBookingId] = useState("");

  const user = state ? currentUser(state) : null;
  const summary = state ? rating(state, shopId) : { count: 0, average: null };
  const allReviews = (state?.reviews ?? []).filter((x) => x.shopId === shopId && !x.hidden);
  const filteredReviews = starFilter
    ? allReviews.filter((rv) => rv.rating === starFilter)
    : allReviews;

  const eligibleBookings =
    state && user?.role === "CUSTOMER"
      ? state.bookings.filter(
          (b) =>
            b.shopId === shopId &&
            b.customerId === user.id &&
            b.status === "COMPLETED" &&
            !b.reviewed,
        )
      : [];
  const activeBookingId = chosenBookingId || eligibleBookings[0]?.id || "";
  const alreadyReviewed =
    !!state &&
    user?.role === "CUSTOMER" &&
    state.bookings.some((b) => b.shopId === shopId && b.customerId === user.id && b.reviewed);

  async function submitReview(e) {
    e.preventDefault();
    if (!activeBookingId || !text.trim()) return;
    try {
      await cmd.mutateAsync({
        kind: "review",
        bookingId: activeBookingId,
        rating: stars,
        text: text.trim(),
      });
      setText("");
      setStars(5);
      setChosenBookingId("");
      toast.success("Thank you! Your review has been published.");
    } catch {
      /* Mutation displays error toast. */
    }
  }

  return (
    <section className="detail-section" id="reviews">
      <div className="flex flex-wrap items-center justify-between gap-3 mb-5">
        <h2 className="mb-0">
          Reviews &amp; ratings{" "}
          <span className="text-sm font-normal text-muted-foreground tabular-nums">
            ({summary.count})
          </span>
        </h2>
        {allReviews.length > 0 && (
          <div className="tabs-row mb-0" role="group" aria-label="Filter reviews by rating">
            {[0, 5, 4, 3, 2, 1].map((n) => (
              <Button
                key={n}
                type="button"
                size="sm"
                variant={starFilter === n ? "default" : "outline"}
                onClick={() => setStarFilter(n)}
              >
                {n === 0 ? "All" : `${n}★`}
              </Button>
            ))}
          </div>
        )}
      </div>

      {/* Rating breakdown summary */}
      <div className="rating-breakdown mb-6">
        <div className="rating-score-panel">
          <div className="rating-big-number tabular-nums">
            {summary.average ? summary.average.toFixed(1) : "—"}
          </div>
          <div className="flex items-center gap-1 text-warning my-1" aria-hidden>
            {[1, 2, 3, 4, 5].map((n) => (
              <Star
                key={n}
                size={14}
                className={
                  summary.average && n <= Math.round(summary.average)
                    ? "fill-current"
                    : "opacity-30"
                }
              />
            ))}
          </div>
          <p className="text-xs text-muted-foreground tabular-nums">
            {summary.count} verified {summary.count === 1 ? "review" : "reviews"}
          </p>
        </div>
        <div className="rating-bars">
          {[5, 4, 3, 2, 1].map((n) => {
            const count = allReviews.filter((rv) => rv.rating === n).length;
            const pct = allReviews.length ? Math.round((count / allReviews.length) * 100) : 0;
            const active = starFilter === n;
            return (
              <button
                key={n}
                type="button"
                className={`rating-bar-btn ${active ? "active" : ""}`}
                aria-pressed={active}
                onClick={() => setStarFilter((curr) => (curr === n ? 0 : n))}
              >
                <span className="tabular-nums">{n}★</span>
                <div className="rating-bar-track">
                  <div className="rating-bar-fill" style={{ width: `${pct}%` }} />
                </div>
                <span className="tabular-nums text-right">{pct}%</span>
              </button>
            );
          })}
        </div>
      </div>

      {/* Customer review submission */}
      <div className="review-composer mb-6">
        {eligibleBookings.length > 0 ? (
          <form className="form-grid" onSubmit={(e) => void submitReview(e)}>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h3 className="text-sm font-semibold">Write a review for {shopName}</h3>
              <span className="text-xs text-muted-foreground">Verified completed visit</span>
            </div>
            {eligibleBookings.length > 1 && (
              <Field label="Select visit">
                <select
                  className="form-input"
                  value={activeBookingId}
                  onChange={(e) => setChosenBookingId(e.target.value)}
                >
                  {eligibleBookings.map((b) => (
                    <option key={b.id} value={b.id}>
                      {formatDate(b.startAt)} · {b.services.map((v) => v.name).join(" + ")}
                    </option>
                  ))}
                </select>
              </Field>
            )}
            <Field label="Overall rating">
              <StarPicker value={stars} onChange={setStars} />
            </Field>
            <Field label="Your experience" hint={`${text.length} / 400 characters`}>
              <textarea
                className="form-input"
                maxLength={400}
                required
                placeholder="Share how the haircut, beard trim, hygiene, or wait time went…"
                value={text}
                onChange={(e) => setText(e.target.value)}
              />
            </Field>
            <div>
              <Button type="submit" disabled={cmd.isPending || !text.trim()}>
                {cmd.isPending ? "Publishing…" : "Submit review"}
              </Button>
            </div>
          </form>
        ) : !user ? (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <p className="text-xs text-muted-foreground m-0">
              Completed an appointment here? Sign in to rate your stylist and share a review.
            </p>
            <Button asChild variant="outline" size="sm">
              <Link to={`/login?next=${encodeURIComponent(`/shops/${shopId}#reviews`)}`}>
                Sign in to review
              </Link>
            </Button>
          </div>
        ) : user.role === "CUSTOMER" ? (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <p className="text-xs text-muted-foreground m-0">
              {alreadyReviewed
                ? "Thanks for reviewing your completed visit at this salon."
                : `Reviews open after you complete a booked visit at ${shopName}.`}
            </p>
            <Button asChild variant="outline" size="sm">
              <Link to={alreadyReviewed ? "/account/bookings" : `/booking/${shopId}/services`}>
                {alreadyReviewed ? "My appointments" : "Book a visit"}
              </Link>
            </Button>
          </div>
        ) : (
          <p className="text-xs text-muted-foreground m-0">
            Customer accounts can leave one verified review after completing an appointment.
          </p>
        )}
      </div>

      {/* Review list */}
      {filteredReviews.map((rv) => (
        <div className="review-row" key={rv.id}>
          <div className="flex justify-between gap-4">
            <h3>{rv.customerName}</h3>
            <span className="text-xs text-warning" aria-label={`${rv.rating} out of 5 stars`}>
              {"★".repeat(rv.rating)}
              {"☆".repeat(5 - rv.rating)}
            </span>
          </div>
          <p>{rv.text}</p>
          <small className="text-xs text-muted-foreground">
            {formatDate(rv.date)} · Verified visit
          </small>
        </div>
      ))}

      {allReviews.length > 0 && !filteredReviews.length && (
        <Empty
          title="No reviews with this rating"
          description="Clear the star filter to read all verified customer reviews."
          action={
            <Button variant="outline" size="sm" onClick={() => setStarFilter(0)}>
              Show all reviews
            </Button>
          }
        />
      )}

      {!summary.count && (
        <Empty
          title="No reviews yet"
          description="Be the first to share a verified review after completing your appointment."
        />
      )}
    </section>
  );
}
