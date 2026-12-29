import Reputation from "@/Reputation";
import { Sessions } from "../workspace/AccessControls";
import Holidays from "./Holidays";
import { useState } from "react";
import { Link } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { Workspace } from "@/features/workspace/layout";

import { Action, Card, Field, Form, Load } from "./common";
import { formatTime, instant, rupees, useResource } from "./api";
import { Resources, Assignments, PeriodForm } from "./resources";
import MediaEditor, { MediaPanel } from "@/features/media/MediaEditor";
import { Checklist } from "./readiness";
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

function Leaves({ root, people, zone, mine = false }) {
  const query = useResource(root + "/leaves");
  const [month, setMonth] = useState("");
  const [staff, setStaff] = useState("");
  const [filter, setFilter] = useState("");
  const current = people?.find((p) => p.id === Number(staff));
  const start = month && instant(month + "-01T00:00", zone);
  const end =
    month &&
    instant(
      new Date(Date.UTC(+month.slice(0, 4), +month.slice(5), 1)).toISOString().slice(0, 16),
      zone,
    );
  return (
    <>
      <Card title={mine ? "Request leave" : "Record authorized leave"}>
        {!mine && (
          <Field
            label="Team member"
            name="person"
            optional
            onChange={(e) => setStaff(e.target.value)}
            options={[
              ["", "Select a team member"],
              ...people.filter((p) => p.status === "ACTIVE").map((p) => [p.id, p.display_name]),
            ]}
          />
        )}
        {(mine || current) && (
          <PeriodForm
            key={staff}
            path={mine ? root + "/leaves" : root + "/staff/" + staff + "/leaves"}
            label={mine ? "Request leave" : "Record approved leave"}
            zone={zone}
            leave
          />
        )}
      </Card>
      <div className="flex gap-3 flex-wrap">
        <Field
          label="Calendar month"
          name="month"
          type="month"
          optional
          onChange={(e) => setMonth(e.target.value)}
        />
        <Field
          label="Leave status"
          name="status"
          optional
          options={[["", "All"], "PENDING", "APPROVED", "REJECTED", "CANCELLED"]}
          onChange={(e) => setFilter(e.target.value)}
        />
      </div>
      <Load query={query}>
        {(rows) => {
          const list = rows.filter(
            (l) =>
              (!filter || filter === l.status) &&
              (!month ||
                (Date.parse(l.starts) < Date.parse(end) && Date.parse(l.ends) > Date.parse(start))),
          );
          return list.length ? (
            list.map((l) => (
              <Card
                key={l.id}
                title={
                  (mine
                    ? "My leave"
                    : (people.find((p) => p.id === l.staff_id)?.display_name ?? "Former member")) +
                  " · " +
                  l.status
                }
              >
                <p>
                  {formatTime(l.starts, zone)} – {formatTime(l.ends, zone)} · {l.reason}
                </p>
                {l.comment && <p>Review · {l.comment}</p>}
                {l.status === "PENDING" &&
                  (mine ? (
                    <Action
                      confirm="Cancel this request?"
                      method="DELETE"
                      path={root + "/leaves/" + l.id + "?version=" + l.version}
                    >
                      Cancel pending request
                    </Action>
                  ) : (
                    <Form
                      method="PATCH"
                      path={root + "/leaves/" + l.id}
                      build={(d) => ({ ...d, version: l.version })}
                      label="Review leave"
                      confirm="Save this decision?"
                    >
                      <Field label="Decision" name="status" options={["APPROVED", "REJECTED"]} />
                      <Field
                        name="comment"
                        label="Review note (required for rejection)"
                        optional
                        maxLength={500}
                      />
                    </Form>
                  ))}
              </Card>
            ))
          ) : (
            <p>No matching leave requests.</p>
          );
        }}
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
function Member({ person, view }) {
  const root = "/staff/shops/" + person.shop_id + "/" + person.id;
  const query = useResource(view === "leave" || view === "profile" ? null : root + "/services");
  if (view === "leave") return <Leaves root={root} zone={person.timezone} mine />;
  if (view === "profile")
    return (
      <Card title={person.display_name}>
        <p>{[person.title, person.level, person.specialization].filter(Boolean).join(" · ")}</p>
        <p>{person.bio}</p>
      </Card>
    );
  return (
    <>
      <Card title={person.display_name}>
        <p>{[person.title, person.level, person.specialization].filter(Boolean).join(" · ")}</p>
        <p>{person.bio}</p>
      </Card>
      <Card title="Assigned services">
        <Load query={query}>
          {(rows) =>
            rows.length ? (
              rows.map((r) => (
                <p key={r.serviceId}>
                  {r.name} · {rupees(r.terms.price)} · {r.terms.duration} min + {r.terms.buffer} min
                  cleanup
                </p>
              ))
            ) : (
              <p>No assignments.</p>
            )
          }
        </Load>
      </Card>
      <Schedule path={root + "/schedule"} readOnly />
      {view === "barber" && <Leaves root={root} zone={person.timezone} mine />}
    </>
  );
}
function Inbox() {
  const inbox = useResource("/staff/invitations");
  return (
    <Card title="Salon invitations">
      <Load query={inbox}>
        {(rows) =>
          rows.length ? (
            rows.map((r) => (
              <section key={r.id} className="space-y-3 border-b pb-4">
                <h3 className="font-semibold">{r.salon}</h3>
                <p>Invitation expires {new Date(r.expires_at).toLocaleString()}.</p>
                <p>Sign in with the invited verified email and use the latest six-digit code.</p>
                <Form
                  path="/staff/invitations/accept"
                  label="Join salon"
                  build={(values) => ({ ...values, invitation: r.id })}
                >
                  <Field
                    name="otp"
                    label="Six-digit invitation code"
                    inputMode="numeric"
                    pattern="[0-9]{6}"
                    minLength={6}
                    maxLength={6}
                    autoComplete="one-time-code"
                  />
                  <Field name="displayName" label="Public display name" maxLength={100} />
                </Form>
                <Action path={"/staff/invitations/" + r.id + "/resend"}>Request a new code</Action>
                <Form
                  path="/staff/invitations/decline"
                  label="Decline invitation"
                  confirm="Decline this invitation?"
                  build={(values) => ({ invitation: r.id, otp: values.otp })}
                >
                  <Field
                    name="otp"
                    label="Six-digit code to decline"
                    inputMode="numeric"
                    pattern="[0-9]{6}"
                    minLength={6}
                    maxLength={6}
                    autoComplete="one-time-code"
                  />
                </Form>
              </section>
            ))
          ) : (
            <p>No pending invitations. Ask your owner to invite your verified email.</p>
          )
        }
      </Load>
      <p>
        Joining one salon cancels your other pending invitations. Requesting a new code has a
        60-second cooldown.
      </p>
    </Card>
  );
}

export function MyTeam({ view = "dashboard", barber = false }) {
  const query = useResource("/staff/memberships");
  return (
    <Workspace>
      <div className="space-y-4">
        <h1>
          {barber
            ? "My barber workspace"
            : view === "leave"
              ? "My leave"
              : view === "profile"
                ? "My profile"
                : "My workplace"}
        </h1>
        {view === "profile" && <Sessions />}
        <Load query={query}>
          {(rows) => {
            if (rows.length > 1) return <p>Multiple workplaces found. Contact support.</p>;
            if (!rows.length)
              return barber ? (
                <p>In Owner → Staff, choose “I also provide services” to set up your profile.</p>
              ) : (
                <Inbox />
              );
            const person = rows[0];
            return (
              <>
                {view === "dashboard" && (
                  <section
                    className="dashboard-section dashboard-section--priority"
                    aria-labelledby="staff-workday-title"
                  >
                    <h2 className="data-title" id="staff-workday-title">
                      Salon membership
                    </h2>
                    <p className="text-sm text-muted-foreground">
                      Your assigned services and read-only schedule are below. Today's appointment
                      list and authorized actions follow in your workday.
                    </p>
                  </section>
                )}
                <h2>{person.shop_name}</h2>
                <Reputation />
                <MediaPanel label="Manage barber photos">
                  <MediaEditor
                    key={"profile" + person.id}
                    title="Barber profile photo"
                    kind="BARBER"
                    shop={person.shop_id}
                    target={person.id}
                  />
                  <MediaEditor
                    key={"portfolio" + person.id}
                    title="Barber portfolio"
                    kind="PORTFOLIO"
                    shop={person.shop_id}
                    target={person.id}
                  />
                </MediaPanel>
                <Member key={person.id} person={person} view={barber ? "barber" : view} />
              </>
            );
          }}
        </Load>
      </div>
    </Workspace>
  );
}
