// Original Phase 10C vector artwork. Drawn for GullyGroom without external source material.
export function GroomingMark({ kind = "haircut", size = 24 }) {
  const common = {
    fill: "none",
    stroke: "currentColor",
    strokeWidth: 1.7,
    strokeLinecap: "round",
    strokeLinejoin: "round",
  };
  const detail = kind.toLowerCase().includes("beard") ? (
    <>
      <path d="M6 9c0 6 2 9 6 10 4-1 6-4 6-10" />
      <path d="M6 9c2 2 4 2 6 0 2 2 4 2 6 0M9 5h6M10 13l2 2 2-2" />
    </>
  ) : kind.toLowerCase().includes("color") ? (
    <>
      <path d="M5 14h14l-2 6H7l-2-6ZM8 14l6-11 3 2-5 9M7 18h10" />
      <path d="M14 5l3 2" />
    </>
  ) : kind.toLowerCase().includes("spa") || kind.toLowerCase().includes("facial") ? (
    <>
      <path d="M7 6h10v11a5 5 0 0 1-10 0V6ZM8 9h8M10 13h.01M14 13h.01M10 17c1.3 1 2.7 1 4 0" />
      <path d="M4 5c1-2 2-3 4-3M20 5c-1-2-2-3-4-3" />
    </>
  ) : kind.toLowerCase().includes("styl") ? (
    <>
      <path d="M4 8h10a4 4 0 0 1 0 8H9l-2 5H4l2-6a4 4 0 0 1-2-7ZM17 9l3-2M18 12h3M17 15l3 2" />
    </>
  ) : (
    <>
      <circle cx="7" cy="7" r="2" />
      <circle cx="7" cy="17" r="2" />
      <path d="M8.5 8.5 20 20M8.5 15.5 20 4M11 12l-2-2" />
      <path d="M3 2v3M5 2v3M3 20v2M5 20v2" />
    </>
  );
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" {...common}>
      {detail}
    </svg>
  );
}

export function SalonPhotoFallback({ name = "Salon", className = "" }) {
  return (
    <div
      className={`salon-photo-fallback ${className}`}
      role="img"
      aria-label={`Photo unavailable for ${name}`}
    >
      <svg viewBox="0 0 240 180" aria-hidden="true" focusable="false">
        <rect
          x="45"
          y="21"
          width="150"
          height="119"
          rx="70"
          fill="none"
          stroke="currentColor"
          strokeWidth="5"
        />
        <path
          d="M56 128h128M73 143h94M87 162h66"
          fill="none"
          stroke="currentColor"
          strokeWidth="4"
          strokeLinecap="round"
        />
        <circle cx="77" cy="122" r="11" fill="none" stroke="currentColor" strokeWidth="4" />
        <circle cx="104" cy="148" r="11" fill="none" stroke="currentColor" strokeWidth="4" />
        <path
          d="m85 129 76-67M111 142l50 20M150 57l14-13M160 161l14 7"
          fill="none"
          stroke="currentColor"
          strokeWidth="4"
          strokeLinecap="round"
        />
      </svg>
      <span>Salon photo unavailable</span>
    </div>
  );
}
