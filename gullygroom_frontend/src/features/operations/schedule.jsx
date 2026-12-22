import { useState } from "react";
import { Button } from "@/components/ui/button";
import { days, useResource, useWrite } from "./api";
import { Card, Load } from "./common";

function problem(input) {
  const normalize = (t) => (t?.length === 5 ? t + ":00" : t);
  const rows = input.map((w) => ({ ...w, starts: normalize(w.starts), ends: normalize(w.ends) }));
  for (const row of rows) {
    if (!row.starts || !row.ends || row.starts >= row.ends)
      return "End times must follow start times.";
    const day = rows.filter((x) => x.weekday === row.weekday && x.workDate === row.workDate);
    if (
      day.some(
        (x) => x !== row && x.kind === row.kind && x.starts < row.ends && x.ends > row.starts,
      )
    )
      return "Hours overlap on " + days[row.weekday - 1] + ".";
    if (
      row.kind === "BREAK" &&
      !day.some((x) => x.kind === "SHIFT" && x.starts <= row.starts && x.ends >= row.ends)
    )
      return "Each break must fit inside a shift.";
  }
}
const isoDay = (date) => new Date(date + "T12:00Z").getUTCDay() || 7;

function Editor({ path, week, root }) {
  const hours = useResource(root + "/business-hours");
  const [rows, setRows] = useState(week.windows);
  const [date, setDate] = useState("");
  const [source, setSource] = useState(1);
  const [targets, setTargets] = useState([]);
  const { send, pending } = useWrite();
  const error = problem(rows);
  function day(weekday, workDate = null) {
    const matches = (r) => r.weekday === weekday && r.workDate === workDate;
    const current = rows.filter(matches);
    const others = rows.filter((r) => !matches(r));
    const add = (kind) => {
      const pair = kind === "BREAK" ? ["13:00", "13:30"] : ["09:00", "18:00"];
      setRows([
        ...others,
        ...current.filter((w) => w.kind !== "OFF"),
        { kind, weekday, workDate, starts: pair[0], ends: pair[1], label: "" },
      ]);
    };
    const off = { kind: "OFF", weekday, workDate, starts: "00:00", ends: "23:59", label: "" };
    const working = current.some((w) => w.kind === "SHIFT");
    return (
      <Card key={workDate || weekday}>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <strong>{workDate || days[weekday - 1]}</strong>
          <label>
            <input
              type="checkbox"
              checked={working}
              onChange={() =>
                working ? setRows(workDate ? [...others, off] : others) : add("SHIFT")
              }
            />{" "}
            {working ? "Working" : workDate ? "Day off" : "Weekly off"}
          </label>
        </div>
        {current
          .filter((w) => w.kind !== "OFF")
          .map((w, i) => {
            const update = (patch) => setRows(rows.map((x) => (x === w ? { ...x, ...patch } : x)));
            return (
              <div key={i} className="flex flex-wrap gap-2 items-end">
                <strong className="text-xs text-orange-600">{w.kind}</strong>
                {["starts", "ends"].map((key) => (
                  <label key={key} className="grid text-xs">
                    {key === "starts" ? "From" : "Until"}
                    <input
                      className="form-input"
                      type="time"
                      value={w[key]}
                      onChange={(e) => update({ [key]: e.target.value })}
                    />
                  </label>
                ))}
                {w.kind === "BREAK" && (
                  <label className="grid text-xs">
                    Break label
                    <input
                      className="form-input"
                      maxLength={80}
                      placeholder="Lunch"
                      value={w.label || ""}
                      onChange={(e) => update({ label: e.target.value })}
                    />
                  </label>
                )}
                <Button
                  size="sm"
                  variant="outline"
                  onClick={() => setRows(rows.filter((x) => x !== w))}
                >
                  Remove
                </Button>
              </div>
            );
          })}
        <div className="flex flex-wrap gap-2">
          {working && (
            <>
              <Button size="sm" variant="outline" onClick={() => add("SHIFT")}>
                Add shift
              </Button>
              <Button size="sm" variant="outline" onClick={() => add("BREAK")}>
                Add break
              </Button>
            </>
          )}
          {workDate && (
            <Button size="sm" variant="outline" onClick={() => setRows(others)}>
              Use weekly hours
            </Button>
          )}
        </div>
      </Card>
    );
  }
  return (
    <>
      <Card title="Use salon opening hours">
        <p>
          Copy open intervals into weekly shifts. This replaces weekly hours and breaks, keeps date
          overrides and only takes effect after you save.
        </p>
        <Load query={hours}>
          {(businessDays) => {
            if (!Array.isArray(businessDays))
              return <p role="alert">Opening hours could not be read.</p>;
            const shifts = businessDays
              .filter((d) => !d.closed)
              .flatMap((d) =>
                (d.intervals || []).map((i) => ({
                  weekday: d.dayOfWeek,
                  workDate: null,
                  kind: "SHIFT",
                  starts: i.startTime,
                  ends: i.endTime,
                })),
              );
            return shifts.length ? (
              <Button
                variant="outline"
                disabled={pending}
                onClick={() => {
                  if (
                    rows.some((r) => !r.workDate) &&
                    !window.confirm("Replace weekly shifts and breaks in this draft?")
                  )
                    return;
                  setRows([...rows.filter((r) => r.workDate), ...shifts]);
                }}
              >
                Copy salon business hours
              </Button>
            ) : (
              <p>Set salon opening hours first.</p>
            );
          }}
        </Load>
      </Card>
      <Card title="Copy weekly hours">
        <label>
          Copy from{" "}
          <select
            className="form-input"
            value={source}
            onChange={(e) => setSource(+e.target.value)}
          >
            {days.map((d, i) => (
              <option key={d} value={i + 1}>
                {d}
              </option>
            ))}
          </select>
        </label>
        <div className="flex flex-wrap gap-3">
          {days.map((d, i) => (
            <label key={d}>
              <input
                type="checkbox"
                checked={targets.includes(i + 1)}
                onChange={(e) =>
                  setTargets(
                    e.target.checked ? [...targets, i + 1] : targets.filter((n) => n !== i + 1),
                  )
                }
              />{" "}
              {d.slice(0, 3)}
            </label>
          ))}
        </div>
        <Button
          disabled={!targets.length}
          onClick={() => {
            const base = rows.filter((w) => !w.workDate && w.weekday === source);
            setRows([
              ...rows.filter((w) => w.workDate || !targets.includes(w.weekday)),
              ...targets.flatMap((weekday) => base.map((w) => ({ ...w, weekday }))),
            ]);
            setTargets([]);
          }}
        >
          Copy to selected days
        </Button>
      </Card>
      {days.map((_, i) => day(i + 1))}
      <Card title="Special dates">
        <p>Replace this date’s weekly hours, including any breaks.</p>
        <label>
          Override date
          <input
            type="date"
            className="form-input"
            value={date}
            onChange={(e) => setDate(e.target.value)}
          />
        </label>
        <Button
          disabled={!date || rows.some((w) => w.workDate === date)}
          onClick={() =>
            setRows([
              ...rows,
              {
                workDate: date,
                weekday: isoDay(date),
                starts: "00:00",
                ends: "23:59",
                kind: "OFF",
              },
            ])
          }
        >
          Add date
        </Button>
      </Card>
      {[...new Set(rows.map((w) => w.workDate).filter(Boolean))].map((d) => day(isoDay(d), d))}
      <div className="sticky bottom-16 sm:bottom-0 bg-background border-t p-3 space-y-2">
        {error && (
          <p role="alert" className="text-red-600">
            {error}
          </p>
        )}
        <div className="flex flex-wrap gap-2">
          <Button
            disabled={pending || !!error}
            onClick={() => send(path, { version: week.version, windows: rows }, "PUT")}
          >
            Save schedule
          </Button>
          <Button variant="outline" disabled={pending} onClick={() => setRows(week.windows)}>
            Reset changes
          </Button>
        </div>
      </div>
    </>
  );
}
export function Schedule({ path, readOnly, root }) {
  const query = useResource(path);
  return (
    <Load query={query}>
      {(week) =>
        readOnly ? (
          <Card title="My schedule">
            {days.map((d, i) => {
              const list = week.windows.filter((w) => !w.workDate && w.weekday === i + 1);
              return (
                <p key={d}>
                  <strong>{d}</strong> ·{" "}
                  {list
                    .map((w) => [w.kind, w.label, w.starts, w.ends].filter(Boolean).join(" "))
                    .join(" / ") || "Off"}
                </p>
              );
            })}
            {week.windows
              .filter((w) => w.workDate)
              .map((w, i) => (
                <p key={i}>
                  {w.workDate} · {w.kind} {w.label} {w.kind !== "OFF" && w.starts + " – " + w.ends}
                </p>
              ))}
          </Card>
        ) : (
          <Editor root={root} key={path + ":" + week.version} path={path} week={week} />
        )
      }
    </Load>
  );
}
