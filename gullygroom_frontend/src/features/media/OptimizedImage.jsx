import { useState } from "react";

export default function OptimizedImage(props) {
  // A refreshed signature or replacement asset starts a new, bounded attempt.
  return <ImageAttempt key={JSON.stringify([props.src, props.sources])} {...props} />;
}

function ImageAttempt({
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
  const [attempt, setAttempt] = useState("responsive");
  const entries = Object.entries(sources || {}).filter(
    ([w, value]) =>
      Number.isInteger(Number(w)) && Number(w) > 0 && typeof value === "string" && value.length,
  );
  const jpeg = entries.find(([, value]) => value.includes(",f_jpg,"))?.[1];
  const responsive = attempt === "responsive";
  const url = responsive ? src || entries[0]?.[1] : jpeg;
  if (!url || attempt === "failed")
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
      key={attempt}
      src={url}
      srcSet={
        responsive && entries.length
          ? entries.map(([w, value]) => value + " " + w + "w").join(", ")
          : undefined
      }
      sizes={responsive && entries.length ? sizes : undefined}
      width={width}
      height={height}
      alt={alt}
      className={className}
      loading={priority ? "eager" : "lazy"}
      fetchPriority={priority ? "high" : "auto"}
      decoding="async"
      referrerPolicy="no-referrer"
      onError={({ currentTarget }) => {
        // Never modify a signed URL. Drop srcSet entirely on the last attempt.
        const failed = currentTarget.currentSrc || currentTarget.src;
        if (responsive && jpeg && failed !== new URL(jpeg, document.baseURI).href) {
          setAttempt("jpeg");
          return;
        }
        setAttempt("failed");
        onError?.();
      }}
    />
  );
}
