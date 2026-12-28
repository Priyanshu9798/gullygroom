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

## Phase 09E.1 measurement gate

The [isolated-browser diagnostic](phase-09e1-browser-profiling.md) did not produce a working browser or any route samples. Thus the proposed hero, card, illustration and animation budgets above cannot yet be compared with measured navigation transfer, LCP, CLS or rendering. Keep them as candidates for Phase 10 design review; first establish a safe local browser trace with synthetic data, then validate desktop/mobile and cold/warm cache separately.

Phase 10 design and animation implementation may be planned after independent backend performance work, but **frontend performance acceptance still requires browser measurements**. The user's reported low available physical memory is a local benchmark constraint, not a waiver or a production performance estimate.

## Phase 10A.1 chair resource estimates

The [3D/WebGL feasibility assessment](phase-10a-3d-webgl-feasibility.md) estimates a new transparent poster at roughly 40–150 kB, a 12–36-frame sequence at roughly 0.24–2.88 MB in total, and an optimized 3D model plus textures at roughly 0.3–2 MB with additional deferred renderer JavaScript potentially in the hundreds of kB. These are **hypothetical planning ranges**, not measured assets or compressed application bundle sizes. A hybrid static hero keeps optional 3D JavaScript/model transfer at zero on initial navigation only if the renderer is genuinely deferred. GPU memory, CPU, frame time, selected responsive image size, LCP, CLS and INP are unmeasured. Do not treat these estimates as approved budgets or evidence that 3D fits the current route. The existing photo may be replaced or retained, so incremental bytes cannot yet be calculated.

## Phase 10A design proposal boundary

The [proposed design system](phase-10a-design-system.md), [motion tiers](phase-10a-motion-design-system.md) and [chair alternatives](phase-10a-homepage-creative-direction.md) add **no approved setting or measured runtime result**. Keep the mobile/desktop hero, card image and illustration targets above as proposed budgets. A static or layered CSS chair pilot is recommended for future approval; image sequence and WebGL remain separate decisions. Actual initial JavaScript transfer, responsive image selection, LCP, CLS, main-thread cost, animation smoothness and mobile rendering remain unmeasured until a working browser is available. No new asset or dependency was added.
