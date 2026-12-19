import { useState } from "react";
import { Armchair, Scissors, UserRound } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Action, Card, Field, Form, Load, Toggle } from "./common";
import { useResource, rupees, formatTime, instant } from "./api";

const categories = ["HAIR", "BEARD", "FACE", "KIDS", "OTHER"];
const names = { staff: "staff member", services: "service", chairs: "chair" };
const statuses = ["ACTIVE", "INACTIVE"];

function Editor({ kind, path, record: r = {}, people, close }) {
  const isStaff = kind === "staff";
  const build = (d) => {
    const version = r.version;
    if (isStaff)
      return {
        ...d,
        version,
        self: !r.id,
        bookable: !!d.bookable,
        experience: d.experience ? +d.experience : null,
      };
    if (kind === "chairs")
      return {
        ...d,
        version,
        number: +d.number,
        preferredStaffId: d.preferredStaffId ? +d.preferredStaffId : null,
      };
    return {
      ...d,
      version,
      duration: +d.duration,
      buffer: +d.buffer,
      featured: !!d.featured,
      displayOrder: +d.displayOrder,
    };
  };
  return (
    <Card title={(r.id ? "Edit " : "Add ") + names[kind]}>
      <Form
        path={r.id ? path + "/" + r.id : path}
        method={r.id ? "PATCH" : "POST"}
        build={build}
        done={close}
      >
        {isStaff ? (
          <>
            <Field name="displayName" label="Display name" value={r.display_name} maxLength={100} />
            <Field
              name="title"
              label="Professional title"
              value={r.title}
              optional
              maxLength={100}
            />
            <Field
              name="experience"
              label="Years of experience"
              value={r.experience}
              optional
              type="number"
              min="0"
              max="90"
            />
            <Field
              name="level"
              label="Experience level"
              options={["JUNIOR", "TRAINEE", "SENIOR"]}
              value={r.level}
            />
            <Field
              name="specialization"
              label="Specialization"
              value={r.specialization}
              optional
              maxLength={160}
            />
            <Field name="bio" label="Biography" value={r.bio} optional maxLength={800} />
            <Toggle name="bookable" value={r.bookable}>
              Accept online bookings as a barber
            </Toggle>
            {!r.id && (
              <p>
                This uses your owner account. Choose whether to take appointments, then assign
                services and add working shifts.
              </p>
            )}
          </>
        ) : (
          <>
            <Field
              name="name"
              label="Name"
              value={r.name}
              maxLength={kind === "chairs" ? 80 : 100}
            />
            <Field
              name="description"
              label="Description"
              value={r.description}
              maxLength={kind === "chairs" ? 500 : 800}
              optional
            />
            <Field
              name="status"
              label="Status"
              options={kind === "chairs" ? [...statuses, "MAINTENANCE"] : statuses}
              value={r.status}
            />
            {kind === "chairs" ? (
              <>
                <Field label="Chair number" name="number" options={[1, 2, 3, 4]} value={r.number} />
                <Field
                  label="Preferred barber"
                  name="preferredStaffId"
                  optional
                  options={[
                    ["", "Flexible"],
                    ...people
                      .filter((p) => p.status === "ACTIVE")
                      .map((p) => [p.id, p.display_name]),
                  ]}
                  value={r.preferred_staff_id}
                />
              </>
            ) : (
              <>
                <Field name="category" label="Category" options={categories} value={r.category} />
                <Field
                  name="price"
                  label="Price (INR)"
                  type="number"
                  min="0"
                  step="0.01"
                  value={r.price}
                />
                <Field
                  name="duration"
                  label="Duration (minutes)"
                  type="number"
                  min="5"
                  max="240"
                  value={r.duration ?? 30}
                />
                <Field
                  name="buffer"
                  label="Cleanup (minutes)"
                  options={[0, 5, 10]}
                  value={r.buffer}
                />
                <Field
                  name="displayOrder"
                  label="Display order"
                  type="number"
                  min="0"
                  value={r.display_order ?? 0}
                />
                <Toggle name="featured" value={r.featured}>
                  Featured service
                </Toggle>
              </>
            )}
          </>
        )}
      </Form>
      <Button variant="outline" onClick={close}>
        Cancel
      </Button>
    </Card>
  );
}
export function PeriodForm({ path, label, zone, leave = false }) {
  const [full, setFull] = useState(false);
  return (
    <Form
      path={path}
      label={label}
      build={(d) => {
        const start = full ? d.date + "T00:00" : d.starts;
        const end = full
          ? new Date(Date.parse(d.date + "T00:00Z") + 86400000).toISOString().slice(0, 16)
          : d.ends;
        if (start >= end) throw Error("End must follow start.");
        return { starts: instant(start, zone), ends: instant(end, zone), reason: d.reason };
      }}
    >
      <p className="text-sm sm:col-span-2">Salon time · {zone}</p>
      {leave && (
        <label className="sm:col-span-2">
          <input type="checkbox" checked={full} onChange={(e) => setFull(e.target.checked)} /> Full
          day
        </label>
      )}
      {full ? (
        <Field name="date" label="Date" type="date" />
      ) : (
        <>
          <Field name="starts" label="Start" type="datetime-local" />
          <Field name="ends" label="End" type="datetime-local" />
        </>
      )}
      <Field name="reason" label="Reason" maxLength={500} />
    </Form>
  );
}
function Maintenance({ path, zone }) {
  const query = useResource(path);
  return (
    <Card title="Chair downtime">
      <PeriodForm path={path} label="Block chair" zone={zone} />
      <Load query={query}>
        {(rows) =>
          rows.map((x) => (
            <div key={x.id} className="space-y-1">
              <p>
                {formatTime(x.starts, zone)} – {formatTime(x.ends, zone)} · {x.reason}
              </p>
              {Date.parse(x.ends) > Date.now() && (
                <Action
                  confirm="Cancel this period?"
                  path={path + "/" + x.id + "?version=" + x.version}
                  method="DELETE"
                >
                  Cancel downtime
                </Action>
              )}
            </div>
          ))
        }
      </Load>
    </Card>
  );
}
export function Resources({ kind, root, rows, people = [], links = [], zone }) {
  const [edit, setEdit] = useState(() =>
    kind === "staff" &&
    !rows.some((r) => r.self) &&
    new URLSearchParams(window.location.search).get("tab") === "self"
      ? {}
      : null,
  );
  const [filter, setFilter] = useState("");
  const [search, setSearch] = useState("");
  const [block, setBlock] = useState(null);
  const [page, setPage] = useState(0);
  const path = root + "/" + kind;
  const visible = rows.filter(
    (r) =>
      r.status !== "ARCHIVED" &&
      (!filter || filter === (r.category ?? r.status)) &&
      (r.name ?? r.display_name).toLowerCase().includes(search.toLowerCase()),
  );
  const last = Math.max(0, Math.ceil(visible.length / 12) - 1);
  const current = Math.min(page, last);
  if (edit)
    return (
      <Editor record={edit} kind={kind} path={path} people={people} close={() => setEdit(null)} />
    );
  const Icon = kind === "chairs" ? Armchair : kind === "services" ? Scissors : UserRound;
  return (
    <>
      <div className="flex flex-wrap items-end gap-3">
        <Field
          label="Search"
          name="search"
          value={search}
          optional
          onChange={(e) => {
            setPage(0);
            setSearch(e.target.value);
          }}
        />
        <Field
          label={kind === "services" ? "Category" : "Status"}
          name="filter"
          value={filter}
          optional
          options={[
            ["", "All"],
            ...(kind === "services"
              ? categories
              : [...statuses, kind === "staff" ? "SUSPENDED" : "MAINTENANCE"]),
          ]}
          onChange={(e) => {
            setPage(0);
            setFilter(e.target.value);
          }}
        />
        <Button
          disabled={
            (kind === "staff" && rows.some((r) => r.self)) ||
            (kind === "chairs" && rows.filter((r) => r.status !== "ARCHIVED").length >= 4)
          }
          onClick={() => setEdit({})}
        >
          {kind === "staff"
            ? rows.some((r) => r.self)
              ? "Owner profile added"
              : "I also provide services"
            : "Add " + names[kind]}
        </Button>
      </div>
      {kind === "staff" && (
        <p className="text-sm">
          Use Invitations to add employees. After they accept, edit their profile to enable online
          bookings, assign services and save shifts.
        </p>
      )}
      {last > 0 && (
        <nav className="flex gap-3 items-center" aria-label="Record pages">
          <Button variant="outline" disabled={!current} onClick={() => setPage(current - 1)}>
            Previous
          </Button>
          <span>
            Page {current + 1} of {last + 1}
          </span>
          <Button
            variant="outline"
            disabled={current === last}
            onClick={() => setPage(current + 1)}
          >
            Next
          </Button>
        </nav>
      )}
      {!visible.length && <p className="notice-box">No matching records.</p>}
      <div className="grid gap-4 xl:grid-cols-2">
        {visible.slice(current * 12, current * 12 + 12).map((r) => {
          const url = path + "/" + r.id;
          return (
            <Card key={r.id + ":" + r.version}>
              <div className="flex gap-3 items-center">
                <Icon className="text-orange-500" />
                <h2 className="font-bold text-lg">
                  {r.number ? "#" + r.number + " · " : ""}
                  {r.display_name ?? r.name}
                </h2>
              </div>
              <p className="text-xs font-semibold tracking-wide">
                {r.status} {r.featured ? " · Featured" : ""}
              </p>
              {kind === "staff" ? (
                <>
                  <p>
                    {[
                      r.title,
                      r.level,
                      r.experience != null ? r.experience + " years" : "",
                      r.specialization,
                    ]
                      .filter(Boolean)
                      .join(" · ")}
                  </p>
                  <p>{r.bio}</p>
                  <p>
                    {r.bookable ? "Online bookings enabled" : "Online bookings disabled"} ·{" "}
                    {r.linked ? "Linked account" : "Offline profile"}
                  </p>
                  <Action
                    confirm="Change employment status?"
                    path={url + "/status"}
                    method="PATCH"
                    body={{
                      version: r.version,
                      status: r.status === "ACTIVE" ? "INACTIVE" : "ACTIVE",
                    }}
                  >
                    {r.status === "ACTIVE" ? "Deactivate" : "Activate"}
                  </Action>
                </>
              ) : (
                <>
                  <p>{r.description}</p>
                  {kind === "chairs" ? (
                    <>
                      <p>
                        Preferred barber ·{" "}
                        {people.find((p) => p.id === r.preferred_staff_id)?.display_name ??
                          "Flexible"}
                      </p>
                      <Button
                        variant="outline"
                        onClick={() => setBlock(block === r.id ? null : r.id)}
                      >
                        Maintenance
                      </Button>
                      {block === r.id && <Maintenance path={url + "/unavailability"} zone={zone} />}
                    </>
                  ) : (
                    <>
                      <p>
                        {r.category} · {rupees(r.price)} · {r.duration} min + {r.buffer} min cleanup
                      </p>
                      <p>
                        {
                          links.filter(
                            (l) =>
                              l.service_id === r.id &&
                              l.active &&
                              people.some((p) => p.id === l.staff_id && p.status === "ACTIVE"),
                          ).length
                        }{" "}
                        assigned · Order {r.display_order}
                      </p>
                      <details>
                        <summary className="cursor-pointer">
                          {r.has_image ? "Replace" : "Upload"} service image
                        </summary>
                        <Form
                          path={url + "/image?version=" + r.version}
                          method="PUT"
                          build={(_, form) => form}
                          label="Upload"
                        >
                          <Field
                            type="file"
                            label="JPEG or PNG up to 1 MiB"
                            name="file"
                            accept="image/jpeg,image/png"
                          />
                        </Form>
                      </details>
                    </>
                  )}
                </>
              )}
              <div className="flex gap-2 flex-wrap">
                <Button variant="outline" size="sm" onClick={() => setEdit(r)}>
                  Edit
                </Button>
                <Action
                  path={url + "?version=" + r.version}
                  method="DELETE"
                  confirm="Archive this record? It will no longer be usable."
                >
                  Archive
                </Action>
              </div>
            </Card>
          );
        })}
      </div>
    </>
  );
}
export function Assignments({ root, staff, services, links }) {
  return (
    <div className="grid gap-4 xl:grid-cols-2">
      {!services.length && <p>Add a service first.</p>}
      {services.map((s) => {
        const link = links.find((l) => l.staff_id === staff && l.service_id === s.id);
        return (
          <Card key={s.id + ":" + link?.version} title={s.name}>
            <p>
              Base · {rupees(s.price)} / {s.duration} min · {s.status}
            </p>
            <p>{link?.active ? "Assigned" : "Not assigned"} · Save each service separately.</p>
            <Form
              label="Save assignment"
              path={root + "/staff/" + staff + "/services/" + s.id}
              method="PUT"
              build={(d) => ({
                customPrice: d.price || null,
                customDuration: d.duration ? +d.duration : null,
                version: link?.version,
                active: d.active === "yes",
              })}
            >
              <Field
                name="price"
                label="Custom price (INR)"
                optional
                type="number"
                step="0.01"
                min="0"
                value={link?.custom_price}
                placeholder="Inherit"
              />
              <Field
                name="duration"
                label="Custom minutes"
                optional
                type="number"
                min="5"
                max="240"
                value={link?.custom_duration}
                placeholder="Inherit"
              />
              <Field
                name="active"
                label="Offer this service"
                value={link ? (link.active ? "yes" : "no") : ""}
                options={[
                  ["", "Choose assignment"],
                  ["yes", "Assign to this barber"],
                  ["no", "Keep unassigned"],
                ]}
              />
            </Form>
          </Card>
        );
      })}
    </div>
  );
}
