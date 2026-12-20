import { Link } from "react-router-dom";
import { useFavorites, useSavedPage } from "./lib/favourites";

export function SavedList() {
  const { rows = [], query, busy, toggleFavorite } = useFavorites();
  const { current, last, setPage, items } = useSavedPage(rows);
  if (!query || query.isPending) return <p role="status">Loading favourites...</p>;
  if (query.isError)
    return (
      <p role="alert">
        Could not load favourites. <button onClick={() => query.refetch()}>Retry</button>
      </p>
    );
  if (!items.length)
    return (
      <p>
        No saved favourites yet. <Link to="/shops">Explore salons</Link>
      </p>
    );
  return (
    <section aria-label="Saved salons and barbers">
      {items.map((r) => (
        <article
          className="my-3 flex flex-wrap items-center gap-4 rounded-xl border p-4"
          key={r.slug + ":" + r.staff}
        >
          <h2>
            {r.staff ? (r.display_name || "Barber") + " at " : ""}
            {r.name}
          </h2>
          <span>
            {r.votes === 0
              ? "New"
              : r.votes
                ? r.average + "/5 (" + r.votes + ")"
                : "Rating unavailable"}
          </span>
          {r.available ? (
            <Link
              className="underline"
              to={
                "/booking/" +
                encodeURIComponent(r.slug) +
                "/services" +
                (r.staff ? "?staff=" + r.staff : "")
              }
            >
              Book appointment
            </Link>
          ) : (
            <span>Unavailable</span>
          )}
          <button className="p-3" disabled={busy} onClick={() => toggleFavorite(r.slug, r.staff)}>
            Remove
          </button>
        </article>
      ))}
      {current > 0 && <button onClick={() => setPage(current - 1)}>Previous favourites</button>}
      {current < last && <button onClick={() => setPage(current + 1)}>More favourites</button>}
    </section>
  );
}
