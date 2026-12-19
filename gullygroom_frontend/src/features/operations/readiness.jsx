import { Link } from "react-router-dom";
import { Card, Load } from "./common";
import { useResource } from "./api";

const labels = {
  PUBLICATION: "Publication and approval",
  SERVICES: "Active service",
  BOOKABLE_STAFF: "Bookable barber",
  CHAIRS: "Active chair",
  HOURS: "Opening hours",
  ASSIGNMENTS: "Service assignment",
  SHIFTS: "Staff shifts",
};

export function Checklist({ shop }) {
  const query = useResource("/visits/readiness/" + shop.id + "/details");
  function destination(target) {
    const nested = ["assignments", "invitations"].includes(target);
    return (
      "/owner/" +
      (nested ? "staff" : target) +
      "?shop=" +
      shop.id +
      (nested ? "&tab=" + target : "")
    );
  }
  return (
    <Card title={shop.name + " · Booking setup"}>
      <Load query={query}>
        {(report) => {
          if (!report?.checks?.length)
            return <p role="alert">No setup information returned. Refresh to retry.</p>;
          const done = report.checks.filter((c) => c.ready).length;
          return (
            <>
              <p>
                {report.published ? "Published" : "Not published"} ·{" "}
                <strong>
                  {report.ready ? "Ready for online bookings" : "Online booking unavailable"}
                </strong>
              </p>
              <p>
                {report.instant ? "Automatic acceptance" : "Owner approval required"} ·{" "}
                <Link className="underline" to="/owner/calendar">
                  Booking rules
                </Link>
              </p>
              <p>
                {done} of {report.checks.length} steps complete
              </p>
              <progress
                aria-label="Booking setup progress"
                className="w-full accent-orange-600"
                value={done}
                max={report.checks.length}
              />
              {!report.ownerProfile && (
                <div className="notice-box">
                  <strong>Will you take appointments yourself?</strong>
                  <div className="flex flex-wrap gap-4 py-2">
                    <Link className="underline" to={destination("staff") + "&tab=self"}>
                      Yes, add me as a barber
                    </Link>
                    <Link className="underline" to={destination("invitations")}>
                      No, invite a barber
                    </Link>
                  </div>
                </div>
              )}
              <ul className="divide-y">
                {report.checks.map((c) => (
                  <li key={c.code} className="py-2">
                    <Link className="font-semibold underline" to={destination(c.target)}>
                      {labels[c.code]}
                    </Link>
                    {c.ready ? " · Complete" : " · " + c.message}
                  </li>
                ))}
              </ul>
              {report.options.unavailable.map((item) => (
                <p key={item.service}>
                  <strong>{item.treatment}</strong> · {item.message}{" "}
                  <Link
                    className="underline"
                    to={destination(report.checks.find((c) => c.code === item.code).target)}
                  >
                    Review setup
                  </Link>
                </p>
              ))}
              <p className="text-sm">
                One configured service is enough to open bookings. Available times also depend on
                breaks, leave and existing appointments.
              </p>
            </>
          );
        }}
      </Load>
    </Card>
  );
}
