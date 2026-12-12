// Larger pieces used by the owner's area: weekly hours editor, photo gallery editor and the bookings chart.

import { useRef, useState } from "react";
import { ArrowDown, ArrowUp, Copy, Trash2, Upload } from "lucide-react";
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { shopImages } from "@/components/shared/ui";
import { defaultWeek, terminal } from "@/mocks/engine";
import { indiaDate, nextDate } from "@/config/brand";

export { describeDay } from "@/mocks/engine";

// Day names, with Sunday first to match how hours are stored.
export const dayNames = [
  "Sunday",
  "Monday",
  "Tuesday",
  "Wednesday",
  "Thursday",
  "Friday",
  "Saturday",
];

// The order days are shown in: Monday first, Sunday last.
const order = [1, 2, 3, 4, 5, 6, 0];

// Outer envelope of a week: earliest start and latest end across open days.
export function envelope(week, fallback) {
  const open = week.filter((d) => d.open);
  return open.length
    ? { start: Math.min(...open.map((d) => d.start)), end: Math.max(...open.map((d) => d.end)) }
    : fallback;
}

// The seven-row table for opening hours and a daily break.
export function WeekHoursEditor({ value, base, onChange, label }) {
  const week = value?.length === 7 ? value : defaultWeek(base.start, base.end);
  const set = (index, patch) =>
    onChange(week.map((d, i) => (i === index ? { ...d, ...patch } : d)));
  const num = (v) => (v === "" ? null : Number(v));

  return (
    <fieldset className="week-editor">
      <legend>{label}</legend>
      <div className="week-row week-head" aria-hidden>
        <span>Day</span>
        <span>Opens</span>
        <span>Closes</span>
        <span>Break from</span>
        <span>Break to</span>
        <span />
      </div>
      {order.map((i) => {
        const d = week[i];
        if (!d) return null;
        const name = dayNames[i] ?? "";
        return (
          <div className="week-row" key={i}>
            <label className="filter-option week-day">
              <input
                type="checkbox"
                checked={d.open}
                onChange={(e) => set(i, { open: e.target.checked })}
              />
              {name}
            </label>
            {d.open ? (
              <>
                <div className="min-w-0">
                  <span className="text-[11px] text-muted-foreground sm:hidden mb-1 block">
                    Opens (24h)
                  </span>
                  <input
                    className="form-input"
                    type="number"
                    min={0}
                    max={23}
                    aria-label={`${name} start hour`}
                    value={d.start}
                    onChange={(e) => set(i, { start: Number(e.target.value) })}
                  />
                </div>
                <div className="min-w-0">
                  <span className="text-[11px] text-muted-foreground sm:hidden mb-1 block">
                    Closes (24h)
                  </span>
                  <input
                    className="form-input"
                    type="number"
                    min={1}
                    max={24}
                    aria-label={`${name} end hour`}
                    value={d.end}
                    onChange={(e) => set(i, { end: Number(e.target.value) })}
                  />
                </div>
                <div className="min-w-0">
                  <span className="text-[11px] text-muted-foreground sm:hidden mb-1 block">
                    Break from
                  </span>
                  <input
                    className="form-input"
                    type="number"
                    min={0}
                    max={23}
                    placeholder="—"
                    aria-label={`${name} break start hour`}
                    value={d.breakStart ?? ""}
                    onChange={(e) => set(i, { breakStart: num(e.target.value) })}
                  />
                </div>
                <div className="min-w-0">
                  <span className="text-[11px] text-muted-foreground sm:hidden mb-1 block">
                    Break to
                  </span>
                  <input
                    className="form-input"
                    type="number"
                    min={1}
                    max={24}
                    placeholder="—"
                    aria-label={`${name} break end hour`}
                    value={d.breakEnd ?? ""}
                    onChange={(e) => set(i, { breakEnd: num(e.target.value) })}
                  />
                </div>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="col-span-2 sm:col-span-1 min-h-[40px] sm:min-h-[32px]"
                  aria-label={`Copy ${name} to every day`}
                  onClick={() => onChange(week.map(() => ({ ...d })))}
                >
                  <Copy />
                  Copy to all
                </Button>
              </>
            ) : (
              <span className="week-closed">Closed</span>
            )}
          </div>
        );
      })}
      <small>Whole hours, 24-hour clock. Leave both break boxes empty for no break.</small>
    </fieldset>
  );
}

// The built-in demo photos an owner can pick.
const presets = [
  { key: "gents", name: "Classic barbershop" },
  { key: "ladies", name: "Beauty lounge" },
  { key: "unisex", name: "Unisex hair studio" },
  { key: "hero", name: "Grooming studio" },
];

// Upload limits: 3 MB per picture, 5 pictures per salon.
const MAX_BYTES = 3 * 1024 * 1024;
const MAX_PHOTOS = 5;

// Makes an uploaded picture smaller so it fits cleanly in browser storage.
async function shrink(file) {
  const bitmap = await createImageBitmap(file);
  const scale = Math.min(1, 900 / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(bitmap.width * scale);
  canvas.height = Math.round(bitmap.height * scale);
  canvas.getContext("2d")?.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  return canvas.toDataURL("image/webp", 0.7);
}

// Add, upload, reorder and remove salon photos. The first photo is the cover.
export function GalleryEditor({ shop, onChange }) {
  const input = useRef(null);
  const [busy, setBusy] = useState(false);
  const gallery = shop.gallery?.length ? shop.gallery : [shop.image];
  const urls = shopImages({ ...shop, gallery });

  const move = (i, by) => {
    const next = [...gallery];
    const a = next[i];
    const b = next[i + by];
    if (a === undefined || b === undefined) return;
    next[i] = b;
    next[i + by] = a;
    onChange(next);
  };

  const upload = async (files) => {
    const file = files?.[0];
    if (!file) return;
    if (!["image/jpeg", "image/png", "image/webp"].includes(file.type)) {
      toast.error("Choose a JPG, PNG or WebP photo. Video is not supported.");
      return;
    }
    if (file.size > MAX_BYTES) {
      toast.error("Each photo must be 3 MB or smaller.");
      return;
    }
    setBusy(true);
    try {
      onChange([...gallery, await shrink(file)]);
    } catch {
      toast.error("That photo could not be read. Try another file.");
    } finally {
      setBusy(false);
      if (input.current) input.current.value = "";
    }
  };

  const full = gallery.length >= MAX_PHOTOS;

  return (
    <div className="form-grid">
      <ul className="gallery-editor">
        {gallery.map((key, i) => (
          <li key={`${i}-${key.slice(0, 24)}`}>
            <img
              src={urls[i]}
              alt={`Salon photo ${i + 1}${i === 0 ? " (cover)" : ""}`}
              width={300}
              height={225}
              referrerPolicy="no-referrer"
            />
            <span className="status">{i === 0 ? "Cover photo" : `Photo ${i + 1}`}</span>
            <div className="record-actions">
              <Button
                type="button"
                variant="outline"
                size="sm"
                aria-label={`Move photo ${i + 1} earlier`}
                disabled={i === 0}
                onClick={() => move(i, -1)}
              >
                <ArrowUp />
              </Button>
              <Button
                type="button"
                variant="outline"
                size="sm"
                aria-label={`Move photo ${i + 1} later`}
                disabled={i === gallery.length - 1}
                onClick={() => move(i, 1)}
              >
                <ArrowDown />
              </Button>
              <Button
                type="button"
                variant="outline"
                size="sm"
                aria-label={`Remove photo ${i + 1}`}
                disabled={gallery.length === 1}
                onClick={() => onChange(gallery.filter((_, n) => n !== i))}
              >
                <Trash2 />
              </Button>
            </div>
          </li>
        ))}
      </ul>
      <div className="record-actions">
        {presets.map((p) => (
          <Button
            key={p.key}
            type="button"
            variant="outline"
            size="sm"
            disabled={full || gallery.includes(p.key)}
            onClick={() => onChange([...gallery, p.key])}
          >
            Add “{p.name}”
          </Button>
        ))}
        <Button
          type="button"
          variant="outline"
          size="sm"
          disabled={full || busy}
          onClick={() => input.current?.click()}
        >
          <Upload />
          {busy ? "Preparing…" : "Upload a photo"}
        </Button>
        <input
          ref={input}
          type="file"
          accept="image/jpeg,image/png,image/webp"
          className="sr-only"
          aria-label="Upload a salon photo"
          onChange={(e) => void upload(e.target.files)}
        />
      </div>
      <p className="notice-box">
        Up to {MAX_PHOTOS} photos, 3 MB each, no video. The first photo is your cover. Save to keep
        your changes.{full ? " Remove a photo to add another." : ""}
      </p>
    </div>
  );
}

// A bar chart of bookings over the next seven days.
export function BookingsChart({ bookings }) {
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
