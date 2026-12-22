import { terminal } from "@/mocks/engine";
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { indiaDate, nextDate } from "@/config/brand";
export default function BookingsChart({ bookings }) {
  const data = Array.from({ length: 7 }, (_, i) => {
    const day = nextDate(i);
    const rows = bookings.filter((b) => indiaDate(new Date(b.startAt)) === day);
    return {
      day: day.slice(5),
      Active: rows.filter((b) => !terminal.includes(b.status)).length,
      Completed: rows.filter((b) => b.status === "COMPLETED").length,
    };
  });

  if (!data.some((d) => d.Active || d.Completed)) {
    return (
      <p className="notice-box">
        No appointments in the next 7 days yet. This chart fills in from your appointment book.
      </p>
    );
  }

  return (
    <div
      className="chart-box"
      role="img"
      aria-label={`Appointments for the next 7 days: ${data.map((d) => `${d.day} ${d.Active + d.Completed}`).join(", ")}`}
    >
      <ResponsiveContainer width="100%" height="100%">
        <BarChart data={data} margin={{ top: 8, right: 8, left: -24, bottom: 0 }}>
          <CartesianGrid vertical={false} stroke="var(--border)" />
          <XAxis dataKey="day" tickLine={false} axisLine={false} fontSize={11} />
          <YAxis allowDecimals={false} tickLine={false} axisLine={false} fontSize={11} />
          <Tooltip cursor={{ fill: "var(--secondary)" }} />
          <Bar dataKey="Active" stackId="a" fill="var(--primary)" />
          <Bar dataKey="Completed" stackId="a" fill="var(--foreground)" />
        </BarChart>
      </ResponsiveContainer>
    </div>
  );
}
