# Phase 10B local asset inventory

Phase 10C adds only original inline SVG code artwork for grooming categories and the honest missing-live-photo fallback. See [Phase 10C assets](phase-10c-assets.md). Existing editorial-photo and optional GLB rights remain unresolved.

| Asset | Purpose | Source | Size | Rights / optimization |
| --- | --- | --- | ---: | --- |
| `gullygroom_frontend/public/barber-chair.glb` | Optional local desktop cinematic chair | User supplied model via the standalone prototype | 913,980 B | Distribution license unverified; excluded from Git; loading requires local `VITE_ENABLE_CHAIR_GLB=true` opt-in |
| `gullygroom_frontend/public/chair-poster.svg` | Static and reduced-motion chair illustration | Original vector drawn for this integration | 1,666 B | Local vector, fixed dimensions |
| `gullygroom_frontend/src/assets/images/gents-*.webp` | Editorial banner, never a specific live listing claim | Existing customer-app local image variants | 16.9–92.0 kB | WebP and responsive; provenance and release license unverified |
| Existing salon upload URLs | Live listing cards | Salon media through existing API and `ShopCard` | Varies | Existing responsive/fallback behavior; verify each salon's rights in operational process |
| Inline SVG scissors | Illustrated banner | Original code in `HomeArtwork.jsx` | Included in JS | Two blades share a pivot; reduced-motion rule stops animation |
| Existing DM Sans / Manrope | Application typography | Existing frontend font setup | Existing | No new font package; confirm font serving/license before release |

No external image URL, purchased asset or new stock library was added. Prototype fictional salon fixtures remain outside the real customer frontend.

The reproducible checkpoint defaults to the original local `chair-poster.svg` with search and discovery fully usable. An optional local evaluation may enable the GLB only when the untracked file is present. The missing-GLB loader path also returns to the poster. A production build with the GLB temporarily absent passed and emitted no GLB. This is technical fallback evidence, not commercial rights clearance for the GLB or existing editorial photography.
