# Phase 10A proposed motion system

No motion implementation or dependency change occurred. Existing CSS has reduced-motion rules and `tw-animate-css`; Motion, GSAP, Three.js and React Three Fiber are absent. Prefer CSS transforms/opacity and existing tooling for a small pilot. Verify actual frames and input responsiveness in a working browser before accepting any animation.

| Tier | Proposed duration/easing | Use | Fallback |
| --- | --- | --- | --- |
| Functional | 80–160 ms ease-out | Button press, focus, search suggestion highlight | Immediate state change with same accessible name. |
| Component | 160–240 ms ease-out | Dialog/drawer open, tab underline, feedback | Instant open/close and preserved focus management. |
| Editorial | 250–450 ms ease-out | Optional section entrance when visible | Static content visible without script or scroll. |
| Cinematic | No approved timing | Optional homepage chair storytelling after a measured pilot | Static chair image or illustration; all search/booking controls remain usable. |

These timings are design candidates. No continuous parallax or full-page animation in operational workspaces. Restrict animations to compositor-friendly properties where possible; reserve dimensions to prevent layout shift. Respect `prefers-reduced-motion: reduce`, pause offscreen work, and provide a static fallback for no-JS, low-power devices and failed asset loading. Do not trap focus, obscure error text, delay a booking confirmation, or animate financial/MFA states in a way that changes their meaning. Use a pause control for any unavoidable long-running decorative motion. Phase 10 budget targets remain proposals until browser LCP, CLS, transfer, long tasks and motion smoothness can be measured.

## Phase 10A.1 3D boundary

The [feasibility assessment](phase-10a-3d-webgl-feasibility.md) treats scroll-linked chair rotation as an optional later enhancement behind a static poster. Native scrolling and search remain independent of animation. A future renderer must update on demand, stop offscreen or hidden, handle context loss and release GPU resources. No 3D timing, library, model, asset size or runtime behavior is approved or measured. On reduced motion or unusable WebGL, the chair and all decorative story elements remain static while the marketplace stays functional.
