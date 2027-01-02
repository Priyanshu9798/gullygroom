import VerificationDocuments from "@/features/media/VerificationDocuments";
import Reputation from "@/Reputation";
import MediaEditor, { MediaPanel } from "@/features/media/MediaEditor";
import { Checklist } from "@/features/operations/readiness";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { Empty, Photo, StatusBadge } from "@/components/shared/ui";
import { Workspace } from "../layout";

export function OwnerDevelopmentDashboard({ shop, shops }) {
  return (
    <Workspace>
      <div className="workspace-header">
        <div>
          <div className="eyebrow">Salon owner workspace</div>
          <h1>Business overview</h1>
          <p>{shop ? shop.name : "Start by adding your first salon."}</p>
        </div>
      </div>
      {shops.length > 0 && (
        <ul className="mb-5">
          {shops.map((item) => (
            <li key={item.id} className="summary-line">
              <Link to={"/owner/settings?shop=" + item.id}>
                {item.name} #{item.id}
              </Link>
              <Link to={"/owner/approval?shop=" + item.id}>
                {item.status || "Status unavailable"}
              </Link>
            </li>
          ))}
        </ul>
      )}
      {shop ? (
        <section className="dashboard-hero-card">
          <div className="dashboard-hero-main">
            <div className="dashboard-hero-thumb">
              <Photo shop={shop} />
            </div>
            <div className="min-w-0 flex-1">
              <div className="flex flex-wrap items-center gap-2 mb-1.5">
                <StatusBadge value={shop.status} />
              </div>
              <h2 className="text-lg font-bold leading-tight">{shop.name}</h2>
              <p className="text-xs text-muted-foreground mt-1">
                {shop.area}, Jabalpur · {shop.type?.toLowerCase()} salon
              </p>
            </div>
          </div>
          <Button asChild>
            <Link to="/owner/settings">Manage salon details</Link>
          </Button>
        </section>
      ) : (
        <Empty
          compact
          title="Your first salon starts here"
          description="Create a draft and submit it for the administrator to review."
          action={
            <Button asChild>
              <Link to="/owner/onboarding">Add a salon</Link>
            </Button>
          }
        />
      )}
      {shops.map((item) => (
        <div key={item.id}>
          <Checklist shop={item} />
          <Reputation shop={item} />
          <Link to="/owner/reviews">Respond to salon reviews</Link>
        </div>
      ))}
      {shops.map((item) => (
        <MediaPanel label={"Manage photos · " + item.name} key={"media" + item.id}>
          <MediaEditor title="Choose salon cover" kind="COVER" shop={item.id} target={item.id} />
          <MediaEditor title="Salon gallery" kind="GALLERY" shop={item.id} target={item.id} />
        </MediaPanel>
      ))}
      {shops.map((item) => (
        <details key={"docs" + item.id}>
          <summary>Verification · {item.name}</summary>
          <VerificationDocuments shop={item.id} />
        </details>
      ))}
      <p className="notice-box mt-5">
        <Link className="font-semibold text-primary" to="/owner/readiness">
          Check operational readiness
        </Link>{" "}
        · Manage staff, services and chairs before enabling appointments.
      </p>
    </Workspace>
  );
}
