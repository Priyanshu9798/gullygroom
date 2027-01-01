import { ReviewList } from "@/ReviewDiscussion";
import { Workspace } from "../layout";

export function OwnerReviewsPanel({ shops }) {
  return (
    <Workspace>
      <h1>Salon reviews</h1>
      {!shops.length && <p>No salons yet.</p>}
      {shops.map((shop) => (
        <section key={shop.id}>
          <h2>{shop.name}</h2>
          <ReviewList shop={shop.id} />
        </section>
      ))}
    </Workspace>
  );
}
