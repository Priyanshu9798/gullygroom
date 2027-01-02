import { PublishedReviews } from "@/VisitReview";
import { useFavorites } from "@/lib/favourites";
import { useState } from "react";
import OptimizedImage from "@/features/media/OptimizedImage";
import { GroomingMark } from "@/features/public/GroomingArtwork";
import { Link } from "react-router-dom";
import { apiBaseUrl } from "@/config/brand";
import { Card, Load } from "./common";
import { rupees, useResource } from "./api";
function BarberReviews({ slug, staff }) {
  const [open, setOpen] = useState(false);
  return (
    <details onToggle={(e) => setOpen(e.currentTarget.open)}>
      <summary>Barber reviews</summary>
      {open && <PublishedReviews slug={slug} staff={staff} />}
    </details>
  );
}
function Gallery({ items, label }) {
  const [limit, setLimit] = useState(6);
  if (!items.length) return null;
  return (
    <section aria-label={label}>
      <div className="grid grid-cols-2 gap-2 md:grid-cols-3">
        {items.slice(0, limit).map((item, i) => (
          <OptimizedImage
            key={item.id}
            sources={item.sources}
            delivery={item.delivery}
            sizes="(max-width:767px) 45vw, (max-width:1280px) 31vw, 408px"
            className="w-full rounded-xl aspect-[4/3] object-cover"
            alt={label + " " + (i + 1)}
          />
        ))}
      </div>
      {limit < items.length && (
        <button type="button" className="py-3 underline" onClick={() => setLimit(limit + 6)}>
          Show more photos
        </button>
      )}
    </section>
  );
}
export function Directory({ slug, media = [], showGallery = true }) {
  const photo = (kind, target) => media.find((m) => m.kind === kind && m.target === target);
  const root = "/shops/" + encodeURIComponent(slug);
  const services = useResource(root + "/services");
  const team = useResource(root + "/staff");
  const { account, isFavorite, toggleFavorite, saving } = useFavorites(
    (team.data ?? []).map((p) => [slug, p.id]),
  );
  const chairs = useResource(root + "/chairs");
  return (
    <div id="service-menu" className="grid gap-4 mt-6">
      {showGallery && (
        <Gallery label="Salon gallery" items={media.filter((m) => m.kind === "GALLERY")} />
      )}
      <Card title="Service menu">
        <Load query={services}>
          {(rows) =>
            rows.length ? (
              rows.map((s) => (
                <div key={s.id} className="flex gap-4 border-t pt-3">
                  <span className="salon-service-icon" aria-hidden="true">
                    <GroomingMark kind={s.category || s.name} />
                  </span>
                  {photo("SERVICE", s.id) ? (
                    <OptimizedImage
                      alt={s.name}
                      sources={photo("SERVICE", s.id).sources}
                      delivery={photo("SERVICE", s.id).delivery}
                      className="size-20 rounded-lg object-cover"
                      sizes="80px"
                    />
                  ) : (
                    s.has_image && (
                      <OptimizedImage
                        width={80}
                        height={80}
                        sizes="80px"
                        className="size-20 rounded-lg object-cover"
                        alt={s.name}
                        src={apiBaseUrl + root + "/services/" + s.id + "/image"}
                      />
                    )
                  )}
                  <div>
                    <strong>
                      {s.name} · {rupees(s.price)}
                    </strong>
                    <p>
                      {s.duration} minutes · {s.category} {s.featured ? " · Featured" : ""}
                    </p>
                    <p>{s.description}</p>
                    {s.unavailableReason ? (
                      <p className="py-3 font-medium">Unavailable · {s.unavailableReason}</p>
                    ) : (
                      <Link
                        className="inline-block font-semibold py-3 underline"
                        to={"/booking/" + encodeURIComponent(slug) + "/services?services=" + s.id}
                      >
                        Choose {s.name}
                      </Link>
                    )}
                  </div>
                </div>
              ))
            ) : (
              <p>No services listed.</p>
            )
          }
        </Load>
      </Card>
      <Card title="Meet the team">
        <Load query={team}>
          {(rows) =>
            rows.length ? (
              rows.map((p) => (
                <div key={p.id}>
                  {photo("BARBER", p.id) && (
                    <OptimizedImage
                      sources={photo("BARBER", p.id).sources}
                      delivery={photo("BARBER", p.id).delivery}
                      width={96}
                      height={96}
                      sizes="96px"
                      className="size-24 rounded-full object-cover"
                      alt={p.display_name}
                    />
                  )}
                  <strong>{p.display_name}</strong>{" "}
                  <span>
                    {p.votes === 0
                      ? "New"
                      : p.votes
                        ? p.average + "/5 (" + p.votes + ")"
                        : "Rating unavailable"}
                  </span>
                  <BarberReviews slug={slug} staff={p.id} />
                  {account && (
                    <button
                      className="p-3 underline"
                      disabled={saving}
                      aria-pressed={isFavorite(slug, p.id)}
                      onClick={() => toggleFavorite(slug, p.id)}
                    >
                      {isFavorite(slug, p.id) ? "Remove saved barber" : "Save barber"}
                    </button>
                  )}
                  <Gallery
                    label={p.display_name + " portfolio"}
                    items={media.filter((m) => m.kind === "PORTFOLIO" && m.target === p.id)}
                  />
                  <p>
                    {[
                      p.title,
                      p.experience != null ? p.experience + " years of experience" : "",
                      p.specialization,
                    ]
                      .filter(Boolean)
                      .join(" · ")}
                  </p>
                  {p.services.map((s) => (
                    <p key={s.serviceId}>
                      {s.name} · {rupees(s.terms.price)} · {s.terms.duration} min
                    </p>
                  ))}
                </div>
              ))
            ) : (
              <p className="team-empty-state" role="status">
                No team members with bookable services and shifts are listed by this salon yet.
                Check the available services and times when booking.
              </p>
            )
          }
        </Load>
      </Card>
      <Card title="Operational chairs">
        <Load query={chairs}>
          {(rows) =>
            rows.length ? (
              rows.map((c) => (
                <p key={c.number}>
                  #{c.number} · {c.name}
                </p>
              ))
            ) : (
              <p>No operational chairs listed.</p>
            )
          }
        </Load>
        <p>Chair status does not indicate appointment availability.</p>
      </Card>
    </div>
  );
}
