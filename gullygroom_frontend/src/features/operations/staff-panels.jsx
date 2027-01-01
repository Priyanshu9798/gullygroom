import Reputation from "@/Reputation";
import { Sessions } from "../workspace/AccessControls";
import { Workspace } from "@/features/workspace/layout";
import { Action, Card, Field, Form, Load } from "./common";
import { rupees, useResource } from "./api";
import MediaEditor, { MediaPanel } from "@/features/media/MediaEditor";
import { Schedule } from "./schedule";
import { Leaves } from "./leaves";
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
