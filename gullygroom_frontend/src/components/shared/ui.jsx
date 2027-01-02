// Small building blocks reused on many screens: photos, status labels, empty states, form fields and pop-ups.

import { useState } from "react";
import { CalendarDays, AlertCircle, Scissors } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogTitle, DialogDescription } from "@/components/ui/dialog";
import { shopImages, images, variants } from "@/features/media/presets";
import OptimizedImage from "@/features/media/OptimizedImage";
import { SalonPhotoFallback } from "@/features/public/GroomingArtwork";
import { dataMode } from "@/config/brand";

// A salon photo, with an editorial placeholder fallback if an uploaded or remote image fails to load.
export function Photo({
  shop,
  className = "",
  eager = false,
  index = 0,
  thumbnail = false,
  sizes,
}) {
  const list = shopImages(shop);
  const fallback = list[index] ?? list[0];
  const custom = index === 0 && Object.keys(shop.cover ?? {}).length && !shop.gallery?.length;
  const src = custom ? shop.cover[640] || Object.values(shop.cover)[0] : fallback;
  const sources = custom
    ? shop.cover
    : variants[Object.keys(images).find((k) => images[k] === src)];
  const placeholder =
    dataMode === "http" ? (
      <SalonPhotoFallback name={shop.name} className={className} />
    ) : (
      <div
        className={`flex h-full w-full flex-col items-center justify-center gap-2 bg-secondary p-4 text-center text-muted-foreground ${className}`}
        role="img"
        aria-label={`${shop.name} photo placeholder`}
      >
        <span className="grid h-11 w-11 place-items-center rounded-full bg-card text-primary shadow-xs">
          <Scissors size={20} />
        </span>
        <span className="text-xs font-semibold text-foreground">{shop.name}</span>
        {shop.area && <span className="text-[11px] text-muted-foreground">{shop.area}</span>}
      </div>
    );
  if (!src) return placeholder;

  return (
    <OptimizedImage
      delivery={custom ? shop.coverDelivery : undefined}
      maxWidth={thumbnail ? 640 : undefined}
      sources={
        thumbnail && sources && Object.keys(sources).some((w) => Number(w) <= 640)
          ? Object.fromEntries(Object.entries(sources).filter(([w]) => Number(w) <= 640))
          : sources
      }
      sizes={sizes}
      priority={eager}
      className={className}
      src={src}
      alt={`${shop.name} — salon interior`}
      width={900}
      height={675}
      referrerPolicy="no-referrer"
      loading={eager ? "eager" : "lazy"}
      placeholder={placeholder}
    />
  );
}

// A small coloured label: green for good, amber for waiting, red for stopped.
export function StatusBadge({ value }) {
  const success = ["CONFIRMED", "COMPLETED", "APPROVED", "ACTIVE", "Open now", "RESOLVED"];
  const warning = ["AWAITING_APPROVAL", "PENDING", "CHANGES_REQUESTED", "CHECKED_IN", "IN_SERVICE"];
  const danger = ["SUSPENDED", "CANCELLED", "REJECTED", "NO_SHOW"];

  const tone = success.includes(value)
    ? "success"
    : warning.includes(value)
      ? "warning"
      : danger.includes(value)
        ? "danger"
        : "";

  return (
    <span className={`status ${tone}`}>
      {String(value)
        .toLowerCase()
        .replaceAll("_", " ")
        .replace(/^./, (c) => c.toUpperCase())}
    </span>
  );
}

// A friendly message shown when a list has nothing in it.
export function Empty({
  title = "Nothing here yet",
  description = "Your next appointment starts with a little exploring.",
  action,
  compact = false,
}) {
  return (
    <div className={`empty-state ${compact ? "empty-state--compact" : ""}`}>
      <CalendarDays size={30} />
      <h2>{title}</h2>
      <p>{description}</p>
      {action}
    </div>
  );
}

// Shown when something could not load, with a 'Try again' button.
export function ErrorState({ error, retry }) {
  return (
    <div className="empty-state" role="alert">
      <AlertCircle />
      <h2>Something needs attention</h2>
      <p>{error?.message || "Please try again."}</p>
      {retry && (
        <Button variant="outline" onClick={retry}>
          Try again
        </Button>
      )}
    </div>
  );
}

// A form field: label on top, the input, and an optional hint.
export function Field({ label, children, hint }) {
  return (
    <label className="field">
      {label}
      {children}
      {hint && <small>{hint}</small>}
    </label>
  );
}

// A pop-up window.
export function Modal({ title, description, open, onClose, children }) {
  return (
    <Dialog
      open={open}
      onOpenChange={(v) => {
        if (!v) onClose();
      }}
    >
      <DialogContent className="max-h-[90dvh] overflow-y-auto overflow-x-hidden modal-scroll">
        <DialogTitle>{title}</DialogTitle>
        <DialogDescription>{description ?? "Make your selection below."}</DialogDescription>
        {children}
      </DialogContent>
    </Dialog>
  );
}

// A button that first asks for a reason in a pop-up, then runs the action.
export function Confirm({ title, description, onConfirm, children }) {
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);

  return (
    <>
      <Button variant="outline" size="sm" className="min-h-[40px]" onClick={() => setOpen(true)}>
        {children}
      </Button>
      <Modal title={title} description={description} open={open} onClose={() => setOpen(false)}>
        <form
          className="form-grid"
          onSubmit={async (e) => {
            e.preventDefault();
            setBusy(true);
            try {
              await onConfirm(reason);
              setReason("");
              setOpen(false);
            } catch {
              /* Mutation presents error. */
            } finally {
              setBusy(false);
            }
          }}
        >
          <Field label="Reason or note">
            <textarea
              className="form-input"
              required
              value={reason}
              onChange={(e) => setReason(e.target.value)}
            />
          </Field>
          <Button disabled={busy}>{busy ? "Saving…" : "Confirm"}</Button>
        </form>
      </Modal>
    </>
  );
}
