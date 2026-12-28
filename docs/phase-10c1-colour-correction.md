# Phase 10C.1 focused colour correction and local visual evidence

**28 December 2026.** This is a focused palette correction across existing customer and administrator surfaces, not approval or implementation of the discovery/detail wireframes. The local branch remains `feature/phase-10-frontend-design-system`; no Git checkpoint is created here.

## Why the previous palette looked beige

Both apps use Tailwind 4 mappings in `src/styles.css`. The customer body and hero token used `oklch(0.99199 0.00734 80.72)` (approximately `#FFFCF7`), with `--secondary: oklch(0.97251 0.01983 70)` (approximately `#FFF4E8`) on broad banners and sections. The administrator had an even warmer body token. Both apps also had hardcoded `#fffcf7`, `#fff4e8` and `#eae4dc` in workspace rules near the end of the stylesheet, overriding the semantic system. The shared header used the page background, and browser theme metadata still used `#fbf8f4`. These combined to make beige visible even where cards were white.

## Implemented palette

| Role | Previous | Revised |
| --- | --- | --- |
| Customer page/hero | approximately `#FFFCF7` | `#FFFEFC` |
| Administrator page | warmer OKLCH ivory | `#FFFEFC` |
| Navigation/card | page tint / white | `#FFFFFF` |
| Secondary section | approximately `#FFF4E8` | `#FFF9F5` |
| Muted / soft peach | warm muted | `#FFF5ED` |
| Selected surface | previous peach | `#FFEEE2` |
| Brand orange | `#F26322` approximate | `#F26322` exact conversion |
| Action / hover | action `#C43F0C` approximate / 90% opacity | `#C43F0C` / `#A93408` |
| Text / muted text | approximately same | `#242424` / `#66615C` |
| Border | `#EAE4DC` approximate | `#EDE9E5` |

New semantic tokens also define decorative `#FF783D` and optional botanical `#70856A`. CSS stores sRGB-equivalent OKLCH values. Existing success, warning, error and financial semantics remain unchanged. The administrator's separate dark `--hero-surface` is retained for an older white-text hero; its dashboard and shared navigation receive the new light tokens. The customer chair arch has a lighter 12 px inset and a softened border; the chair model, poster, motion and GLB opt-in remain unchanged. Shared action buttons now use the explicit darker hover token. Old hardcoded workspace colours were updated in both apps, and the HTML browser theme colour now matches the page.

Calculated sRGB ratios: white on action orange **5.17:1**; white on hover orange **6.60:1**; brand orange on near-white **3.16:1** (large display text only); charcoal on near-white **15.40:1**; muted text on near-white **6.08:1**. The neutral border is only **1.21:1** against white, so actual input/control boundary and focus-state compliance need browser review; calculations alone do not establish WCAG conformance.

## Verification and limits

Focused routing tests passed: 13 customer and 3 administrator methods. Both production builds passed. Customer lint passed with one existing `HomeChairStage` hook warning. Administrator full lint retains 52 formatting errors and two warnings in unchanged files; ESLint on the three changed administrator JSX files passed. Local Chrome headless rendered desktop 1440×900 and emulated 390×844 homepage screenshots from the customer production preview. Both show the near-white body/hero, white header, orange display line and action, and lighter chair arch. The browser rendered the HTTP app with the backend unavailable; actual salon cards, dashboard pages, API interactions and computed-colour values were **not** verified. No before screenshot or pixel-diff evidence was captured. Mobile visual approval, full browser accessibility journeys and performance measurements remain open.

Manual review: run the backend using the documented local setup, then `cd gullygroom_frontend` and `npm.cmd run dev -- --host 127.0.0.1`; open `http://127.0.0.1:3000/` at 1440×900 and 390×844. Check body, header, hero and chair arch computed backgrounds; scroll every homepage section, then `/shops`, `/account/profile`, owner/staff dashboards and the separate administrator app with permitted local accounts. Verify cards, controls, selected states, contrast, overflow, focus and reduced motion. Do not opt into the unlicensed local GLB for release acceptance. Record screenshots and explicit desktop/mobile approval before closing visual work.
