import { useState } from "react";

export default function OptimizedImage({
  sources = {},
  src,
  alt,
  width = 640,
  height = 480,
  sizes = "(max-width: 640px) 100vw, 360px",
  priority = false,
  className = "",
  onError,
}) {
  const [broken, setBroken] = useState();
  const entries = Object.entries(sources || {}).filter(
    ([w, value]) =>
      Number.isInteger(Number(w)) && Number(w) > 0 && typeof value === "string" && value.length,
  );
  const url = src || entries[0]?.[1];
  if (!url || broken === url)
    return (
      <span
        role="img"
        aria-label={alt + " unavailable"}
        className={"inline-grid place-items-center bg-stone-100 text-stone-600 " + className}
        style={{ aspectRatio: width + "/" + height }}
      >
        Photo unavailable
      </span>
    );
  return (
    <img
      src={url}
      srcSet={
        entries.length ? entries.map(([w, value]) => value + " " + w + "w").join(", ") : undefined
      }
      sizes={entries.length ? sizes : undefined}
      width={width}
      height={height}
      alt={alt}
      className={className}
      loading={priority ? "eager" : "lazy"}
      fetchPriority={priority ? "high" : "auto"}
      decoding="async"
      referrerPolicy="no-referrer"
      onError={() => {
        setBroken(url);
        onError?.();
      }}
    />
  );
}
