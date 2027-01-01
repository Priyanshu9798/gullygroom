import { useState } from "react";
import { Action, Card, Field, Form, Load } from "./common";
import { formatTime, instant, useResource } from "./api";
export function Leaves({ root, people, zone, mine = false }) {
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
