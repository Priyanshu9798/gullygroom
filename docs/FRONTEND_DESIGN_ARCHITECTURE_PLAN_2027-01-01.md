# Customer and Admin frontend design and architecture plan

## Guardrails

- Keep Customer and Admin deployments separate. Do not change backend contracts, payment policy, authorization, API routes, or role boundaries as part of presentation and structure work.
- Preserve current uncommitted work in both worktrees. In `.audit-be8`, the homepage redesign, service category query mapping, QA evidence, reports, and release files are in progress and are not disposable.
- Treat the attached `gullygroom_urban_editorial_grooming (1).md` as design direction. Confirm each proposed interaction against current UI and API behavior before implementation.
- Keep the optional chair GLB and standalone prototype outside the required frontend path. Use existing local image assets unless image provenance and redistribution rights are established.
- No deployment or publication in this plan.

## Product direction from the brief

- Public homepage: editorial photography and Playfair Display accents, balanced with clear discovery and booking actions.
- Search, booking, accounts, and role workspaces: predictable utility layouts with low-friction controls and explicit loading, empty, error, and disabled states.
- Shared system: consistent semantic colors, typography, spacing, shapes, focus states, and interaction timing across both expressions.
- Accessibility: measured contrast, visible keyboard focus, non-color status signals, usable touch targets, and reduced-motion support.
- Content: use available salon data and reviews. Do not add unsupported features, ratings, statistics, or offers.

## Phases and acceptance gates

### 0. Baseline and change map

- Record both worktree statuses and identify protected uncommitted files.
- Map current public, booking, authentication, customer, owner, staff, and admin routes to their components and API operations.
- Record current test, build, bundle, and desktop/mobile preview baselines where the local environment supports them.
- Gate: no source changes until the route and API behavior map is clear.

### 1. Shared design tokens (started)

- Translate the brief's palette and typography into existing semantic CSS tokens, retaining accessible foreground/action pairs and existing utility classes.
- Add shared spacing, radius, elevation, focus, and motion tokens without changing component appearance initially.
- Gate: token contrast calculations and build pass; visual snapshots or browser captures show no broad regression.

### 2. Component and state inventory

- Inventory shared buttons, inputs, dialogs, alerts, badges, cards, and loading/empty/error states.
- Check keyboard, screen-reader names, focus visibility, touch size, zoom, and reduced motion on representative public and workspace flows.
- Gate: findings are recorded with route, state, and severity; no component is replaced without caller coverage.

### 3. Public discovery and booking usability

- Review homepage, salon search/filtering, salon detail, service selection, slot selection, quote, confirmation, and recovery states.
- Simplify interaction order while preserving URLs, server quotes, existing search/filter parameters, authentication redirects, and booking request shapes.
- Gate: affected discovery, API, auth, and booking tests pass; live data remains authoritative.

### 4. Role workspace consistency

- Review customer, owner, staff, and admin navigation and repeated component patterns.
- Improve consistency and comprehension in small route groups, preserving role gates, MFA, logout, and current actions.
- Gate: role-specific tests and keyboard review pass for each changed route group.

### 5. Architecture cleanup

- Decompose oversized files behind stable existing exports, starting with the public catalogue and then route composition/API concerns only when tests define behavior.
- Separate server data, UI state, presentation, and transport responsibilities incrementally; do not change API semantics during extraction.
- Avoid deleting files or dependencies until imports, dynamic imports, runtime paths, builds, and package manifests prove they are unused.
- Gate: focused tests before and after each extraction; full suite and production build after each bounded phase.

### 6. CSS organization and responsive acceptance

- Organize styles by ownership while retaining selector behavior and design tokens. Preserve the in-progress homepage styles.
- Inspect 360, 390, 768, 1024, 1440 px and wide desktop, including overflow, image loading, font fallback, focus, contrast, and reduced motion.
- Gate: screenshot/DOM review plus affected interaction tests. No claim of WCAG conformance without complete audit evidence.

### 7. Release readiness (separate approval)

- Verify Customer/Admin build IDs, asset hashes, same-origin JSON API routing, auth/session behavior, role journeys, booking contract, release artifacts, and rollback references.
- Keep local work and Development approval separate from Production deployment approval.
- Gate: explicit release review and approval. This plan does not authorize deployment.

## First implementation slice

Make the existing design tokens accurately expose the brief's two connected expressions while keeping rendered components unchanged. Start by inventorying token consumers and defining shared Outfit UI typography, Playfair editorial typography, and semantic palette aliases. Do not mass-replace component classes or colors in the same change. Verify the frontend build and token consumers before extending the palette to components.
