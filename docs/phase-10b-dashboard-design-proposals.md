# Phase 10 dashboard layout proposals — approved for local implementation

These are layout proposals based on existing React routes and workspaces. They make no permission, API, policy or workflow change. The shared light colour system and modern sans-serif apply to all roles; decorative 3D and cinematic motion stay on the public homepage.

**Approval status:** The Phase 10 dashboard implementation brief explicitly approves all four role layouts and a light theme. Customer: upcoming appointment with discovery fallback. Owner: today's business overview with urgent actions. Staff: next appointment followed by chronological day schedule. Administrator: critical exceptions with platform health and operations. Responsive mobile decisions are delegated to implementation. Design approval authorizes local implementation; browser visual, accessibility, security and production acceptance remain separate gates.

## Customer account

**Current evidence:** `customer.jsx` has bookings with Upcoming/Past/Cancelled tabs, next-visit spotlight, quick re-book, favourites, notifications, profile and support. Routes remain guarded by `RequireRole`.

- **Desktop:** a compact account header, then next appointment and actions first; history and saved salons beneath. Side navigation: Bookings, Saved, Notifications, Profile, Support. One prominent action at a time.
- **Mobile:** stacked next-visit card followed by the three booking tabs; use existing mobile navigation, with no second competing bottom bar. Keep check-in details visible within an appointment.
- **States:** empty upcoming view links to salon discovery; loading skeleton preserves card height; errors offer retry without hiding already known appointment details. Confirmation and cancellation remain in current flows.
- **Approval question:** confirm that next appointment, rather than saved salons or account offers, should lead the customer account screen.

## Salon owner

**Current evidence:** `owner.jsx` includes salon summary, today's bookings, pending requests, projected value, staff/services and operational settings. Existing route and tenant checks are authoritative.

- **Desktop:** operational overview with today's bookings and pending decisions at top; left navigation for Overview, Appointments, Calendar/Availability, Services, Staff, Salon profile, Reviews and financial views already supported. Keep financial values labelled by their actual meaning and date range.
- **Mobile:** today's actionable queue first, then a compact appointments list and access to service/staff settings. Avoid wide KPI grids and hidden financial statuses.
- **States:** distinguish zero bookings from API failure; show pending verification or restricted actions explicitly; preserve financial REVIEW visibility and existing transaction semantics.
- **Approval question:** confirm whether today's appointment decisions or financial overview should be the default owner priority.

## Staff

**Current evidence:** `staff.jsx` exposes today's assigned work, checked-in/active/completed counts, appointment details and schedule-related actions. Current role and salon membership enforcement remain intact.

- **Desktop:** a practical day timeline with appointment status, service and customer context; compact schedule panel beside it.
- **Mobile:** vertically ordered next action and today's assignments, with large status controls and no decorative dashboard cards. Keep only currently authorized actions visible.
- **States:** no assigned appointments, loading, conflicting/expired action and API failure have distinct messages. Never imply that a stale action succeeded.
- **Approval question:** confirm whether the next appointment or the full day list should lead the staff mobile view.

## Administrator

**Current evidence:** admin routes include overview, approvals, salons, users, operations, finance, campaigns and security. Protected routes and MFA/authorization controls remain authoritative.

- **Desktop:** dense but readable operational shell; left navigation groups Platform, Reviews/Approvals, Users/Salons, Finance, Operations and Security. Overview emphasizes items requiring action with clear counts and timestamps; financial REVIEW and monitoring remain explicit.
- **Mobile:** task queue and read-only summary first; tables become labelled rows, with critical review actions in dedicated screens. Preserve fresh MFA prompts and sensitive action confirmation.
- **States:** distinguish no alerts from unavailable monitoring, no disputes from failed finance query, and permission denial from empty data. Keep retry and audit context visible.
- **Approval question:** confirm whether approvals and financial exceptions or platform monitoring should lead the administrator overview.

## Phase 10B.1 visual previews

The [isolated desktop and mobile wireframes](phase-10b1-dashboard-wireframes.md) specify hierarchy, existing features, actions, navigation, responsive behavior and critical states for each role. They are proposals only. Four independent approvals remain open.

## Shared approval gate

For each role, approve the information hierarchy and desktop/mobile navigation before implementation. Next work would create low-fidelity wireframes against actual data and then migrate one role at a time with route, permission, keyboard and error-state regression tests. No dashboard source was changed in Phase 10B.
