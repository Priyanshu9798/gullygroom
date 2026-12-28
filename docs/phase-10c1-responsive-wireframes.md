# Phase 10C.1 responsive wireframes for separate approval

These are layout proposals, not rendered product screenshots. The attached reference images guide density and hierarchy. Labels in brackets indicate conditional real data, never fake content. Current source and contract limitations are in the [inventory](phase-10c1-discovery-feature-inventory.csv).

## 1. Discovery desktop · 1280–1440 px

```text
┌───────────────────────────────────────────────────────────────────────────────┐
│ GullyGroom    Location                     Explore salons   Bookings  Account │
├───────────────────────────────────────────────────────────────────────────────┤
│ Find your next fresh look.                                                    │
│ [Location/locality] [Search salon names                         ] [Search]     │
│ [Supported category shortcuts with original labelled illustrations]         │
│ [Filters ▾]  [active filter chips]                                [Reset]     │
│  Expanded in normal flow: [Salon type] [Locality] [Minimum rating] [Saved]   │
│  [Amenity only if real catalogue is wired]                                    │
│ [actual result count] salons                          Sort: [Top rated ▾]    │
│ ┌────────────────┐ ┌────────────────┐ ┌────────────────┐                     │
│ │ real cover     │ │ real cover     │ │ real cover     │                     │
│ │ Name   ♡       │ │ Name   ♡       │ │ Name   ♡       │                     │
│ │ Area · rating  │ │ Area · rating  │ │ Area · rating  │                     │
│ │ View services  │ │ View services  │ │ View services  │                     │
│ └────────────────┘ └────────────────┘ └────────────────┘                     │
│                               [Load more salons]                              │
│ Footer                                                                        │
└───────────────────────────────────────────────────────────────────────────────┘
```

Three compact cards are the default. At 768–1023 px, use two columns and wrap filter controls. At 1024 px, three only if each card retains readable text and action width. The current HTTP contract has no listing service price, category or distance sort, so those labels are absent from live cards and filters.

## 2. Discovery mobile · 320–430 px

```text
┌──────────────────────────────┐
│ Your location       [Account]│
│ [Selected locality]          │
│ [Search salon names       🔍] │
│ [Haircut] [Beard] [More →]    │  labelled, scrollable, supported only
│ Explore salons   [Sort ▾]    │
│ [Filters ▾] [active count]    │
│ ┌ expanded inline panel ───┐ │
│ │ Type / locality / rating  │ │
│ │ Saved       [Clear]       │ │
│ └───────────────────────────┘ │
│ [actual count] results       │
│ ┌───────────────────────────┐ │
│ │[real] Name            ♡   │ │
│ │[photo] Area · rating      │ │
│ │       View services       │ │
│ └───────────────────────────┘ │
│ [more compact salon rows]     │
│ [Load more]                  │
│ Existing role-aware bottom nav│
└──────────────────────────────┘
```

The filter panel pushes results downward and preserves search/category state. At 320 px the card may stack its photo above details if horizontal content cannot fit. No modal or second bottom nav. Loading, empty, error, guest favourite and missing-image states use labelled existing recovery patterns.

## 3. Salon detail desktop · 1280–1440 px

```text
┌───────────────────────────────────────────────────────────────────────────────┐
│ Existing public navigation                                                    │
│ ← Explore salons / [Salon name]                                                │
│ ┌───────────────────────────────────────────┐ ┌───────────────────────────┐ │
│ │ Real salon cover; gallery controls        │ │ Real image if available   │ │
│ └───────────────────────────────────────────┘ └───────────────────────────┘ │
│ [Salon name]  ♡   [actual rating/review count]                                 │
│ [address] [hours when available]                                               │
│ Services  About  Gallery  Reviews                                             │
│ ┌───────────────────────────────────────┐ ┌───────────────────────────────┐ │
│ │ Find your style.                      │ │ Book appointment              │ │
│ │ Category: [real category]             │ │ Selected service only if real  │ │
│ │ Service / duration / price / Choose  │ │ [Continue to service step]    │ │
│ │ More actual service rows              │ └───────────────────────────────┘ │
│ └───────────────────────────────────────┘                                   │
│ About / hours / amenities when supplied                                      │
│ Bookable team · genuine gallery · published reviews                           │
│ Footer                                                                        │
└───────────────────────────────────────────────────────────────────────────────┘
```

At tablet width the booking panel follows service content. No invented slot, total, offer or verification. Gallery may contain zero items.

## 4. Salon detail mobile · 320–430 px

```text
┌──────────────────────────────┐
│ ← Back                   ♡   │
│ [real responsive hero photo] │
│ [gallery count if >1]        │
│ [Salon name, wraps]          │
│ [rating/reviews if known]    │
│ [address, wraps]             │
│ Services About Gallery Reviews│
│ ──────────────────────────── │
│ Find your style.             │
│ [category heading]           │
│ [service] [duration] [price] │
│ [Choose this service]        │
│ [more actual service rows]   │
│ The salon experience         │
│ [gallery if available]       │
│ About / hours / amenities    │
│ Bookable team / reviews      │
│ ──────────────────────────── │
│ [Book appointment          ] │  sticky + safe area, conditional nav decision
└──────────────────────────────┘
```

The proposed sticky bar enters the existing service step and has measured content padding. Its interaction with the existing bottom nav requires separate detail-layout approval and browser validation; no navigation change is implemented here. At 320 px, tabs can scroll horizontally with visible affordance and keyboard focus. All sizes need reflow, contrast, safe-area, long-copy, reduced-motion and no-overlap checks.
