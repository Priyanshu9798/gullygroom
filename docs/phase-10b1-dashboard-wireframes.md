# Phase 10B.1 dashboard layout specifications and isolated wireframes

These are the **approved design hierarchy references** for local implementation, not browser-accepted screens. They use existing route/workspace features and no fabricated counts, accounts, appointments, revenue, alerts, or backend actions. Shared surfaces: cream/white, peach section tint, action orange with verified text contrast, charcoal text, restrained serif page titles and sans-serif controls. Tables, queues and status text stay dense and readable; no 3D or decorative motion. Existing route guards, MFA, tenant checks and API responses remain authoritative.

**Approved direction:** customer—upcoming appointment with salon discovery fallback; owner—today's business overview and urgent pending actions together; staff—next appointment then chronological day schedule; administrator—critical exceptions with platform health and operational overview. The user delegated responsive mobile layout choices. Implementation, visual, accessibility and production acceptance are still unverified.

## Customer account — proposed appointment-first

Supported content: upcoming/past/cancelled bookings, next visit, rebook, saved salons, notifications, profile and support. Desktop: account title and primary `Explore salons` action; side navigation `Bookings / Saved / Notifications / Profile / Support`; main column next visit and booking tabs, then booking history; narrow side panel for saved salons. Mobile: existing app navigation, one-column next visit, booking tabs and cards; saved/profile/support through existing navigation, no competing bottom bar. Keep visit date, time, salon, service and status legible; actions remain subject to existing booking state.

```text
DESKTOP  [Account title]                         [Explore salons]
         [Bookings]   | [Next visit + existing action] | [Saved]
         [Saved]      | [Upcoming | Past | Cancelled]  | [Notifications]
         [Profile]    | [Booking cards / empty state]   |
         [Support]    |                                |
MOBILE   [Account title] [Explore salons]
         [Next visit + existing action]
         [Upcoming | Past | Cancelled]
         [Booking cards / empty state]
         [Existing mobile navigation]
```

Loading, no booking, API failure and unavailable action must differ visibly. **Approval requested:** appointment-first hierarchy and navigation.

## Salon owner — proposed action-first

Supported content: salon summary, today's bookings, pending requests, projected value, staff/services, availability/settings, reviews and existing financial views. Desktop: owner header with salon identity; left route navigation; pending decisions and today's appointments lead the main area, followed by correctly labelled financial summary and management modules. Mobile: actionable queue, today's list, then compact links to staff, services, availability, profile and finance. Never use an unlabeled revenue figure or imply a projected value is settled money.

```text
DESKTOP  [Salon title] [Current status]
         [Overview]     | [Pending decisions] [Today's bookings]
         [Appointments] | [Today's schedule / status]
         [Calendar]     | [Projected value: exact label/date]
         [Services]     | [Staff / services / reviews links]
         [Staff] ...    |
MOBILE   [Salon title] [Pending decisions]
         [Today's bookings]
         [Schedule / management links]
         [Financial summary with exact label]
```

Tenant scope, verification restrictions and refund/settlement states remain as implemented. **Approval requested:** action-first owner overview and navigation.

## Staff — proposed next-appointment-first

Supported content: today's assigned work, appointment details, status counts, schedule and currently authorized status actions. Desktop: day heading; compact next assignment panel beside a chronological list. Mobile: next assignment and its allowed action first, then today's list; large touch targets, no decorative KPI grid. Show only actions returned/authorized for the staff member and salon.

```text
DESKTOP  [Today] [Assigned status summary]
         [Next assigned visit + allowed action] | [Day schedule]
         [Appointment details / state]          | [Later visits]
MOBILE   [Next assigned visit + allowed action]
         [Today: chronological assignments]
         [Appointment detail on selection]
```

Empty assignments, loading, error, conflict and expired action have distinct messaging. **Approval requested:** next-appointment-first staff layout.

## Administrator — proposed exception-first

Supported content: overview, approvals, salons, users, operations, finance, campaigns, security and monitoring. Desktop: compact left navigation grouped by task; overview begins with approvals and financial REVIEW/exception queues with counts and timestamps from real API responses, followed by monitoring status; detail screens retain audit context and MFA prompts. Mobile: task queue and status summary, then route links; dense tables become labelled rows with actions on dedicated detail screens. No aggregate is shown without source/date label.

```text
DESKTOP  [Admin] [Environment / session context]
         [Overview]    | [Approvals requiring action] [Finance REVIEW]
         [Approvals]   | [Operations exceptions]      [Monitoring]
         [Salons/Users]| [Recent context / route links]
         [Finance] ... |
MOBILE   [Admin] [Task queue]
         [Approvals / finance REVIEW / operations]
         [Monitoring summary]
         [Existing protected route navigation]
```

No-alerts and unavailable monitoring differ; permission denial differs from empty data. **Approval requested:** exception-first admin overview and navigation. Approval of any one role does not approve the other three.
