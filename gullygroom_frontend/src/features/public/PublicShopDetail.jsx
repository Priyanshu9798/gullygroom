import { useState } from "react";
import { Link, useHref } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { ArrowLeft, ChevronLeft, ChevronRight, Heart, MapPin, Share2, Star } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogTitle } from "@/components/ui/dialog";
import { Photo, Empty, ErrorState } from "@/components/shared/ui";
import { SalonPhotoFallback } from "./GroomingArtwork";
import OptimizedImage from "@/features/media/OptimizedImage";
import { Directory } from "@/features/operations/directory";
import { PublishedReviews } from "@/VisitReview";
import { api, request } from "@/lib/api/client";
import { useFavorites } from "@/lib/favourites";
import { usePublicSalonHead } from "@/config/publicHead";

function GalleryViewer({ photos, open, setOpen, index, setIndex }) {
  const [touchStart, setTouchStart] = useState(null);
  if (!photos.length) return null;
  const currentIndex = index % photos.length;
  const advance = (delta) =>
    setIndex((current) => (current + delta + photos.length) % photos.length);
  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogContent
        className="salon-gallery-dialog"
        onKeyDown={(event) => {
          if (event.key === "ArrowRight") {
            event.preventDefault();
            advance(1);
          }
          if (event.key === "ArrowLeft") {
            event.preventDefault();
            advance(-1);
          }
        }}
      >
        <DialogTitle>Salon photos</DialogTitle>
        <div
          className="salon-gallery-frame"
          onTouchStart={(event) => setTouchStart(event.touches[0]?.clientX ?? null)}
          onTouchEnd={(event) => {
            if (touchStart == null) return;
            const distance = event.changedTouches[0]?.clientX - touchStart;
            if (Math.abs(distance) > 50) advance(distance < 0 ? 1 : -1);
            setTouchStart(null);
          }}
        >
          <OptimizedImage
            sources={photos[currentIndex].sources}
            delivery={photos[currentIndex].delivery}
            alt={`Salon photo ${currentIndex + 1} of ${photos.length}`}
            className="salon-gallery-image"
            sizes="100vw"
            priority
          />
        </div>
        <div className="salon-gallery-controls">
          <Button
            type="button"
            variant="outline"
            size="icon"
            onClick={() => advance(-1)}
            aria-label="Previous photo"
            disabled={photos.length < 2}
          >
            <ChevronLeft />
          </Button>
          <span aria-live="polite">
            {currentIndex + 1} of {photos.length}
          </span>
          <Button
            type="button"
            variant="outline"
            size="icon"
            onClick={() => advance(1)}
            aria-label="Next photo"
            disabled={photos.length < 2}
          >
            <ChevronRight />
          </Button>
        </div>
      </DialogContent>
    </Dialog>
  );
}

export function PublicShopDetail({ id }) {
  const shopQuery = useQuery({
    queryKey: ["shop", id],
    queryFn: ({ signal }) => api.shop(id, signal),
    enabled: !!id,
    staleTime: 60000,
  });
  const shop = shopQuery.data;
  usePublicSalonHead(shop);
  const slug = shop?.slug || id;
  const mediaQuery = useQuery({
    queryKey: ["public-media", id],
    enabled: !!shop,
    queryFn: ({ signal }) =>
      request(`/shops/${encodeURIComponent(id)}/media`, { skipAuth: true, signal }),
    staleTime: 120000,
    retry: false,
  });
  const reviews = useQuery({
    queryKey: ["public-reviews", slug, 0, "NEWEST", undefined],
    enabled: !!shop,
    queryFn: ({ signal }) =>
      request(`/shops/${encodeURIComponent(slug)}/reviews?page=0&order=NEWEST`, {
        signal,
        skipAuth: true,
      }),
  });
  const { isFavorite, toggleFavorite, saving, needsLogin } = useFavorites([[slug]]);
  const [galleryOpen, setGalleryOpen] = useState(false);
  const [galleryIndex, setGalleryIndex] = useState(0);
  const [shareMessage, setShareMessage] = useState("");
  const href = useHref(`/shops/${encodeURIComponent(slug)}`);

  if (shopQuery.isPending)
    return (
      <main className="container-page salon-detail-page" aria-busy="true">
        <p role="status">Loading salon…</p>
      </main>
    );
  if (shopQuery.isError && shopQuery.error?.status !== 404)
    return (
      <main className="container-page salon-detail-page">
        <ErrorState error={shopQuery.error} retry={() => void shopQuery.refetch()} />
      </main>
    );
  if (!shop)
    return (
      <main className="container-page salon-detail-page">
        <Empty
          title="Salon unavailable"
          description="This salon is not currently listed."
          action={
            <Button asChild>
              <Link to="/shops">Explore salons</Link>
            </Button>
          }
        />
      </main>
    );

  const media = Array.isArray(mediaQuery.data) ? mediaQuery.data : [];
  const cover = Object.keys(shop.cover ?? {}).length
    ? { sources: shop.cover, delivery: shop.coverDelivery }
    : media.find((item) => item.kind === "COVER");
  const photos = [cover, ...media.filter((item) => item.kind === "GALLERY")].filter(Boolean);
  const address = shop.address?.trim();
  const directions = address
    ? `https://www.google.com/maps/dir/?api=1&destination=${encodeURIComponent(address)}`
    : null;
  const summary = reviews.data?.summary;
  const bookingPath = `/booking/${encodeURIComponent(slug)}/services`;
  async function share() {
    const url = new URL(href, window.location.origin).href;
    setShareMessage("");
    if (navigator.share) {
      try {
        await navigator.share({ title: shop.name, url });
        return;
      } catch (error) {
        if (error.name === "AbortError") return;
      }
    }
    try {
      await navigator.clipboard.writeText(url);
      setShareMessage("Salon link copied.");
    } catch {
      setShareMessage(
        "Could not copy the salon link. Use your browser's address bar to share this page.",
      );
    }
  }

  return (
    <main className="container-page salon-detail-page">
      <div className="salon-detail-top">
        <Link to="/shops">
          <ArrowLeft size={18} /> Explore salons
        </Link>
        <div className="salon-detail-actions">
          <button
            type="button"
            onClick={() => toggleFavorite(slug)}
            disabled={saving}
            aria-pressed={isFavorite(slug)}
            aria-label={
              needsLogin
                ? `Sign in to save ${shop.name}`
                : isFavorite(slug)
                  ? `Remove ${shop.name} from saved`
                  : `Save ${shop.name}`
            }
          >
            <Heart size={19} fill={isFavorite(slug) ? "currentColor" : "none"} />
          </button>
          <button type="button" onClick={share} aria-label="Share salon">
            <Share2 size={19} />
          </button>
        </div>
      </div>
      <p className="sr-only" role="status" aria-live="polite">
        {shareMessage}
      </p>
      <div className="salon-detail-cover">
        <Photo
          eager
          shop={{ ...shop, cover: cover?.sources, coverDelivery: cover?.delivery }}
          sizes="(max-width: 767px) 100vw, 1000px"
        />
        {photos.length > 0 && (
          <button
            type="button"
            className="salon-view-photos"
            onClick={() => {
              setGalleryIndex(0);
              setGalleryOpen(true);
            }}
          >
            View photos ({photos.length})
          </button>
        )}
      </div>
      <div className="salon-detail-heading">
        <div>
          <p className="eyebrow">Salon profile</p>
          <h1>{shop.name}</h1>
          <p className="salon-detail-meta">
            {summary?.count ? (
              <>
                <Star size={15} /> {summary.average}/5 · {summary.count} reviews
              </>
            ) : reviews.isPending ? (
              "Loading reviews…"
            ) : reviews.isError ? (
              "Reviews unavailable"
            ) : (
              "No verified reviews yet"
            )}
          </p>
          {address && (
            <p className="salon-detail-address">
              <MapPin size={15} /> {address}
            </p>
          )}
        </div>
        <Button asChild className="salon-book-desktop">
          <Link to={bookingPath}>Book appointment</Link>
        </Button>
      </div>
      <nav className="salon-detail-tabs" aria-label="Salon sections">
        <a href="#service-menu">Services</a>
        <a href="#salon-about">About</a>
        <a href="#salon-gallery">Gallery</a>
        <a href="#reviews">Reviews</a>
      </nav>
      <div className="salon-detail-columns">
        <div>
          <h2 className="salon-editorial-heading">Find your style.</h2>
          <Directory slug={slug} media={media} showGallery={false} />
        </div>
        <aside id="salon-about" className="salon-about">
          <h2>About the salon</h2>
          <p>{shop.description || "No description has been provided."}</p>
          {address && <p>{address}</p>}
          {directions && (
            <a href={directions} target="_blank" rel="noopener noreferrer">
              Get directions
            </a>
          )}
          {shop.phone && (
            <p>
              <a href={`tel:${shop.phone}`}>{shop.phone}</a>
            </p>
          )}
          {shop.amenities?.length > 0 && (
            <div className="salon-amenities">
              <h3>Amenities</h3>
              <ul>
                {shop.amenities
                  .filter((item) => item.active)
                  .map((item) => (
                    <li key={item.id || item.code}>{item.name}</li>
                  ))}
              </ul>
            </div>
          )}
          <h3>Opening hours</h3>
          {shop.businessHours?.length ? (
            shop.businessHours
              .filter((day) => day?.dayOfWeek)
              .map((day) => (
                <p key={day.dayOfWeek}>
                  {["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"][day.dayOfWeek - 1]} ·{" "}
                  {day.closed
                    ? "Closed"
                    : day.intervals
                        ?.map((interval) => `${interval.startTime}–${interval.endTime}`)
                        .join(", ") || "Unavailable"}
                </p>
              ))
          ) : (
            <p>Hours unavailable</p>
          )}
        </aside>
      </div>
      <section id="salon-gallery" className="salon-gallery-section">
        <h2>The salon experience</h2>
        {mediaQuery.isPending ? (
          <p role="status">Loading photos…</p>
        ) : mediaQuery.isError ? (
          <p role="alert">
            Photos temporarily unavailable.{" "}
            <button type="button" onClick={() => void mediaQuery.refetch()}>
              Retry photos
            </button>
          </p>
        ) : photos.length ? (
          <div className="salon-gallery-grid">
            {photos.map((item, index) => (
              <button
                type="button"
                key={item.id || index}
                onClick={() => {
                  setGalleryIndex(index);
                  setGalleryOpen(true);
                }}
                aria-label={`View salon photo ${index + 1}`}
              >
                <OptimizedImage
                  sources={item.sources}
                  delivery={item.delivery}
                  alt={`Salon interior ${index + 1}`}
                  className="salon-gallery-thumb"
                  sizes="(max-width: 600px) 45vw, 320px"
                  placeholder={<SalonPhotoFallback className="salon-gallery-thumb" />}
                />
              </button>
            ))}
          </div>
        ) : (
          <p>No gallery photos yet.</p>
        )}
      </section>
      <PublishedReviews slug={slug} />
      <div className="salon-mobile-book">
        <Button asChild>
          <Link to={bookingPath}>Book appointment</Link>
        </Button>
      </div>
      <GalleryViewer
        photos={photos}
        open={galleryOpen}
        setOpen={setGalleryOpen}
        index={galleryIndex}
        setIndex={setGalleryIndex}
      />
    </main>
  );
}
