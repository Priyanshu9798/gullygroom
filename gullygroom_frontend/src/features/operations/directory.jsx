import { Link } from "react-router-dom";
import { apiBaseUrl } from "@/config/brand";
import { Card, Load } from "./common";
import { rupees, useResource } from "./api";
export function Directory({ slug }) {
  const root = "/shops/" + encodeURIComponent(slug);
  const services = useResource(root + "/services");
  const team = useResource(root + "/staff");
  const chairs = useResource(root + "/chairs");
  return (
    <div id="service-menu" className="grid gap-4 mt-6">
      <Card title="Service menu">
        <Load query={services}>
          {(rows) =>
            rows.length ? (
              rows.map((s) => (
                <div key={s.id} className="flex gap-4 border-t pt-3">
                  {s.has_image && (
                    <img
                      className="size-20 rounded-lg object-cover"
                      alt={s.name}
                      src={apiBaseUrl + root + "/services/" + s.id + "/image"}
                    />
                  )}
                  <div>
                    <strong>
                      {s.name} · {rupees(s.price)}
                    </strong>
                    <p>
                      {s.duration} minutes · {s.category} {s.featured ? " · Featured" : ""}
                    </p>
                    <p>{s.description}</p>
                    {s.unavailableReason ? (
                      <p className="py-3 font-medium">Unavailable · {s.unavailableReason}</p>
                    ) : (
                      <Link
                        className="inline-block font-semibold py-3 underline"
                        to={"/booking/" + encodeURIComponent(slug) + "/services?services=" + s.id}
                      >
                        Choose this service
                      </Link>
                    )}
                  </div>
                </div>
              ))
            ) : (
              <p>No services listed.</p>
            )
          }
        </Load>
      </Card>
      <Card title="Meet the team">
        <Load query={team}>
          {(rows) =>
            rows.length ? (
              rows.map((p) => (
                <div key={p.id}>
                  <strong>{p.display_name}</strong>
                  <p>
                    {[
                      p.title,
                      p.experience != null ? p.experience + " years of experience" : "",
                      p.specialization,
                    ]
                      .filter(Boolean)
                      .join(" · ")}
                  </p>
                  {p.services.map((s) => (
                    <p key={s.serviceId}>
                      {s.name} · {rupees(s.terms.price)} · {s.terms.duration} min
                    </p>
                  ))}
                </div>
              ))
            ) : (
              <p>No barbers have bookable services and shifts yet.</p>
            )
          }
        </Load>
      </Card>
      <Card title="Operational chairs">
        <Load query={chairs}>
          {(rows) =>
            rows.length ? (
              rows.map((c) => (
                <p key={c.number}>
                  #{c.number} · {c.name}
                </p>
              ))
            ) : (
              <p>No operational chairs listed.</p>
            )
          }
        </Load>
        <p>Chair status does not indicate appointment availability.</p>
      </Card>
    </div>
  );
}
