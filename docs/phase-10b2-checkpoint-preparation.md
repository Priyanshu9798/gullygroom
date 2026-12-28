# Phase 10B.2 local checkpoint preparation

**28 December 2026. No files staged or committed.** Branch `feature/phase-10-frontend-design-system`; HEAD `716fb4683a8b1efb959eb4121cb2df686f561668`. The index was empty at review. This inventory is for later approval, not an authorization to commit.

## Current Phase 10 file inventory

### Design and assessment documentation (untracked)

- `docs/phase-10a-3d-webgl-feasibility.md`
- `docs/phase-10a-component-inventory.csv`
- `docs/phase-10a-design-system.md`
- `docs/phase-10a-findings.csv`
- `docs/phase-10a-frontend-architecture-audit.md`
- `docs/phase-10a-frontend-migration-plan.md`
- `docs/phase-10a-homepage-creative-direction.md`
- `docs/phase-10a-motion-design-system.md`
- `docs/phase-10a-route-feature-inventory.csv`
- `docs/phase-10b-dashboard-design-proposals.md`
- `docs/phase-10b1-dashboard-wireframes.md`
- `docs/phase-10b1-homepage-visual-acceptance.md`
- `docs/phase-10b-assets.md`
- `docs/phase-10b-premium-homepage-integration.md`
- `docs/phase-10b2-dashboard-implementation.md`
- `docs/phase-10b2-checkpoint-preparation.md`

### Homepage and discovery implementation

- Modified: `gullygroom_frontend/src/features/public/home.jsx`, `gullygroom_frontend/src/features/public/catalog.jsx`, `gullygroom_frontend/src/styles.css` (also contains dashboard rules).
- Untracked: `gullygroom_frontend/src/features/public/CinematicHero.jsx`, `gullygroom_frontend/src/features/public/HomeArtwork.jsx`, `gullygroom_frontend/src/features/public/HomeChairStage.jsx`.

### Dashboard and navigation implementation

- Customer app: `gullygroom_frontend/src/Visits.jsx`, `gullygroom_frontend/src/components/shared/shell.jsx`, `gullygroom_frontend/src/features/operations/panels.jsx`, `gullygroom_frontend/src/features/workspace/customer.jsx`, `gullygroom_frontend/src/features/workspace/layout.jsx`, `gullygroom_frontend/src/features/workspace/owner.jsx`, `gullygroom_frontend/src/features/workspace/staff.jsx`, plus `gullygroom_frontend/src/styles.css`.
- Administrator app: `gullygroom_admin/src/components/shared/shell.jsx`, `gullygroom_admin/src/features/workspace/admin.jsx`, `gullygroom_admin/src/features/workspace/layout.jsx`, `gullygroom_admin/src/styles.css`.

### Assets and dependencies

- `gullygroom_frontend/public/barber-chair.glb`: user supplied; commercial redistribution rights unverified. **Exclude from the checkpoint pending a license record or replacement.** Its duplicate in `prototype/cinematic-landing/public/barber-chair.glb` is also excluded. `VITE_ENABLE_CHAIR_GLB` now defaults off; a build without this file passed and emitted no GLB.
- `gullygroom_frontend/public/chair-poster.svg`: locally drawn fallback; review SVG and provenance before checkpoint.
- `gullygroom_frontend/package.json`, `gullygroom_frontend/package-lock.json`: homepage Three.js dependency and corresponding lock changes; inspect together with the GLB and fallback decision.
- Existing `gullygroom_frontend/src/assets/images/gents-*.webp` are tracked, not modified in this working tree; their editorial-image provenance/release rights remain unverified. Do not claim commercial clearance from the lack of a new Git diff.

### Tests and outstanding-work documentation

- `gullygroom_frontend/src/test/app-routing.test.jsx`, `gullygroom_frontend/src/test/visits.test.jsx`, `gullygroom_admin/src/test/admin-routing.test.jsx`.
- `docs/gullygroom-master-outstanding-work.csv`, `docs/gullygroom-master-outstanding-work.md`, `docs/gullygroom-remaining-implementation-roadmap.md`, `docs/phase-10-frontend-performance-budget.md`.

## Exclusions and checkpoint sequence

Preserve and exclude the pre-existing Catalyst files `gullygroom_admin/.catalyst/slate-config.toml` and `gullygroom_admin/cli-config.json`. Exclude the untracked standalone `prototype/cinematic-landing/` tree, which has fictional fixtures and a duplicate unlicensed GLB, and the untracked root `package-lock.json` (empty root package set, unrelated to the customer/admin dependency manifests). Exclude `dist`, browser profiles, traces, screenshots, caches, credentials, environment files and logs if any appear. No such generated build files appear in the current Git status.

Recommended future sequence: first review and checkpoint Phase 10A planning documents and the Phase 10B/10B.1/10B.2 evidence reports with their register updates; then resolve the chair GLB and editorial-image rights or select an approved replacement; finally review the homepage and dashboard source, dependency manifest/lockfile and focused tests as one coherent implementation diff. `src/styles.css` contains both homepage and dashboard edits, so split commits require explicit hunk review. Before any checkpoint, refresh status/index, inspect full diffs, run diff checks and a sensitive-file scan, and stage only an approved exact path list. Do not commit an unresolved-rights GLB or imply that a code checkpoint is visual, accessibility, performance or production acceptance.

**Checkpoint authorization update:** The later safe-checkpoint request authorizes committing the verified source with the GLB excluded. The committed default uses the original static SVG poster. The untracked GLB remains available only for local evaluation with explicit `VITE_ENABLE_CHAIR_GLB=true`; rights and browser acceptance remain open. The separate design and source commits may be made when their staged diffs and sensitive-file scans pass.
