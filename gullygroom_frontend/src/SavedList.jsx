import { Link } from "react-router-dom";
import { useState } from "react";
import { useFavorites } from "./lib/favourites";

export function SavedList() {
  const { account } = useFavorites();
  return <SavedPages key={account} />;
}
function SavedPages() {
  const [history, setHistory] = useState([0]);
  const { rows: items = [], query, busy, toggleFavorite } = useFavorites([], history.at(-1));
  const back = history.length > 1 && (
    <button disabled={busy} onClick={() => setHistory(history.slice(0, -1))}>
      Previous favourites
    </button>
  );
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
        {back || "No saved favourites yet."} <Link to="/shops">Explore salons</Link>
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
      {back}
      {query.data.more && (
        <button disabled={busy} onClick={() => setHistory([...history, items.at(-1).id])}>
          More favourites
        </button>
      )}
    </section>
  );
}
