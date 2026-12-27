# Phase 10 frontend media performance budget (proposal)

Phase 09C measured a customer entry chunk of **336.17 kB raw / 105.22 kB gzip** after auth splitting; total emitted JS was **1,217.27 / 366.01 kB**. Phase 09D measured existing local WebP file sizes but could not obtain a browser trace. The numbers below are **planning targets**, not measured current navigation bytes or approved design settings.

| Element | Proposed initial budget | Loading rule |
| --- | --- | --- |
| Mobile hero photo | Aim under 70 KB selected image at typical 1x viewport; revisit at 2x | Prioritize the actual LCP image; preserve its dimensions. |
| Desktop hero photo | Aim under 150 KB selected image | Use responsive `srcSet`/`sizes`; no unnecessary 1920px download. |
| Salon card photos | Aim under 50 KB each at common card width | Lazy-load offscreen cards; preserve aspect ratio and alt text. |
| Barber/botanical illustrations | Prefer compact SVG or CSS when suitable; target under 30 KB combined on initial route | Avoid rasterizing simple vector art and avoid per-image JS. |
| Scissors/comb motion | Prefer CSS/transform animation with reduced-motion alternative | Measure main-thread and frame cost before acceptance. |
| Optional video/image sequence/3D | Zero bytes on initial navigation unless justified by a measured user task | Explicit interaction or visibility-gated loading; separate approval for substantial dependencies/assets. |

Before Phase 10 sign-off, measure cold and warm production-build routes on desktop and mobile with synthetic local data: transfer bytes, image requests, LCP element/time, CLS, long tasks, decoding and reduced-motion behavior. Compare before and after under the same conditions. Do not claim INP from a simple synthetic navigation. Retain current colors, layout, accessibility and booking/security behavior until Phase 10 design approval. The browser launch failure described in [Phase 09D](phase-09d-media-storage-performance.md) is the first measurement blocker to resolve.
