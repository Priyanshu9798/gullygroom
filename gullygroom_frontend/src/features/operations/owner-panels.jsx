import Holidays from "./Holidays";
import { useState } from "react";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { Workspace } from "@/features/workspace/layout";
import { Action, Card, Field, Form, Load } from "./common";
import { formatTime, instant, rupees, useResource } from "./api";
import { Resources, Assignments, PeriodForm } from "./resources";
import { Checklist } from "./readiness";
import { Leaves } from "./leaves";
import { Schedule } from "./schedule";
function Invites({ path, zone }) {
  const query = useResource(path);
  return (
    <>
      <Card title="Invite by email">
        <p>Invite a staff member using their work email.</p>
        <p>The six-digit code is valid for 10 minutes. Delivery is queued.</p>
        <Form label="Queue invitation email" path={path}>
          <Field name="name" label="Staff name" maxLength={100} />
          <Field type="email" label="Team member email" name="email" />
        </Form>
      </Card>
      <Load query={query}>
        {(rows) =>
          rows.length ? (
            rows.map((r) => (
              <Card key={r.id} title={r.email}>
                <p>
                  {r.status} · Expires {formatTime(r.expires_at, zone)}
                </p>
                {r.delivery_status && <p>Invitation email: {r.delivery_status}</p>}
                {r.reissue_required && (
                  <Action
                    path={path + "/" + r.id + "/reissue?version=" + r.version}
                    confirm="Create a new invitation for this invalidated legacy code?"
                  >
                    Reissue invitation
                  </Action>
                )}
                {r.status === "PENDING" && (
                  <div className="flex gap-2">
                    {["resend", "revoke"].map((action) => (
                      <Action
                        key={action}
                        confirm={
                          action === "resend"
                            ? "Replace the current code?"
                            : "Revoke this invitation?"
                        }
                        path={path + "/" + r.id + "/" + action + "?version=" + r.version}
                      >
                        {action === "resend" ? "Resend" : "Revoke"}
                      </Action>
                    ))}
                  </div>
                )}
              </Card>
            ))
          ) : (
            <p>No invitations yet.</p>
          )
        }
      </Load>
    </>
  );
}

function Check({ root, people, chairs, services, zone }) {
  const [result, setResult] = useState();
  return (
    <Card title="Check operational readiness">
      <p>
        Checks the selected resources and cleanup time. Appointment conflicts are outside this
        check.
      </p>
      <Form
        path={root + "/eligibility"}
        build={(d) => ({ ...d, start: instant(d.start, zone) })}
        label="Check resources"
        done={setResult}
      >
        <Field name="staffId" label="Barber" options={people.map((p) => [p.id, p.display_name])} />
        <Field
          name="chairId"
          label="Chair"
          options={chairs.filter((c) => c.status !== "ARCHIVED").map((p) => [p.id, p.name])}
        />
        <Field name="serviceId" label="Service" options={services.map((p) => [p.id, p.name])} />
        <Field name="start" type="datetime-local" label={"Start · " + zone} />
      </Form>
      {result && (
        <div role="status" className="notice-box">
          <strong>
            {result.eligible
              ? "Operational checks passed"
              : result.reasons.map((x) => x.replaceAll("_", " ")).join(" · ")}
          </strong>
          {result.terms && (
            <p>
              {rupees(result.terms.price)} · Service ends {formatTime(result.completion, zone)} ·
              Cleanup ends {formatTime(result.release, zone)}
            </p>
          )}
        </div>
      )}
    </Card>
  );
}

const tabs = {
  staff: "Staff",
  invitations: "Invitations",
  chairs: "Chairs",
  services: "Services",
  assignments: "Assignments",
  schedule: "Schedule",
  holidays: "Holidays and leave",
  readiness: "Readiness",
};
function ShopPanel({ shop, tab, initial }) {
  const root = "/owner/shops/" + shop.id;
  const zone = shop.addressDetails?.timezone || "Asia/Kolkata";
  const [person, setPerson] = useState(initial);
  const team = useResource(tab !== "invitations" ? root + "/staff" : null);
  const catalog = useResource(
    ["services", "assignments", "readiness"].includes(tab) ? root + "/services" : null,
  );
  const chairs = useResource(["chairs", "readiness"].includes(tab) ? root + "/chairs" : null);
  const links = useResource(
    ["services", "assignments"].includes(tab) ? root + "/assignments" : null,
  );
  if (tab === "invitations") return <Invites path={root + "/invitations"} zone={zone} />;
  const outstanding = [team, catalog, chairs, links].find(
    (q) => q.isEnabled && (q.isPending || q.isError),
  );
  if (outstanding) return <Load query={outstanding}>{() => null}</Load>;
  const people = (team.data || []).filter((p) => p.status !== "ARCHIVED");
  const services = (catalog.data || []).filter((s) => s.status !== "ARCHIVED");
  const staff = people.find((p) => p.id === person)?.id ?? people[0]?.id;
  if (tab === "holidays")
    return (
      <>
        <Holidays key={root} path={root + "/holidays"} />
        <Leaves root={root} people={team.data} zone={zone} />
      </>
    );
  if (tab === "readiness")
    return (
      <>
        <Checklist shop={shop} />
        {people.length > 0 &&
          services.length > 0 &&
          chairs.data.some((c) => c.status === "ACTIVE") && (
            <Check
              root={root}
              people={people}
              chairs={chairs.data}
              services={services}
              zone={zone}
            />
          )}
      </>
    );
  if (["staff", "chairs", "services"].includes(tab))
    return (
      <Resources
        root={root}
        kind={tab}
        rows={tab === "chairs" ? chairs.data : tab === "staff" ? people : services}
        people={people}
        links={links.data}
        zone={zone}
      />
    );
  if (!staff) return <p>Add a staff member first.</p>;
  return (
    <>
      <Field
        label="Team member"
        name="member"
        value={staff}
        onChange={(e) => setPerson(+e.target.value)}
        options={people.map((p) => [p.id, p.display_name])}
      />
      {!people.find((p) => p.id === staff && p.status === "ACTIVE" && p.bookable) && (
        <p role="status">
          Enable online bookings for this active barber in Staff before customers can select them.
        </p>
      )}
      {tab === "schedule" ? (
        <Schedule root={root} key={staff} path={root + "/staff/" + staff + "/schedule"} />
      ) : (
        <Assignments key={staff} root={root} staff={staff} services={services} links={links.data} />
      )}
    </>
  );
}
export function Operations({ shops, view, staffId }) {
  const [shopId, setShopId] = useState(() =>
    Number(new URLSearchParams(window.location.search).get("shop")),
  );
  const [tab, setTab] = useState(() => {
    const initial = new URLSearchParams(window.location.search).get("tab");
    return view === "staff" && ["invitations", "assignments"].includes(initial) ? initial : view;
  });
  const shop = shops.find((s) => s.id === shopId) ?? shops[0];
  return (
    <Workspace>
      <div className="space-y-5 min-w-0">
        <div className="eyebrow">Salon operations</div>
        <h1>{tabs[tab]}</h1>
        {!shop ? (
          <Link to="/owner/onboarding">Add your first salon</Link>
        ) : (
          <>
            <Field
              name="salon"
              label="Salon"
              value={shop.id}
              options={shops.map((s) => [s.id, s.name + " #" + s.id])}
              onChange={(e) => setShopId(+e.target.value)}
            />
            <nav className="flex flex-wrap gap-2" aria-label="Operations">
              {Object.entries(tabs).map(([key, name]) => (
                <Button
                  key={key}
                  aria-pressed={tab === key}
                  variant={tab === key ? "default" : "outline"}
                  size="sm"
                  onClick={() => setTab(key)}
                >
                  {name}
                </Button>
              ))}
            </nav>
            {tab !== "readiness" && (
              <Link className="underline" to={"/owner/readiness?shop=" + shop.id}>
                Review booking setup
              </Link>
            )}
            <ShopPanel key={shop.id + tab} shop={shop} tab={tab} initial={staffId} />
          </>
        )}
      </div>
    </Workspace>
  );
}
