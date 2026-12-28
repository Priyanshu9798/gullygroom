# Phase 10D.1 responsive booking wireframes

These are proposed layouts, not approved screens. All names, dates, amounts and staff in a rendered preview must come from the API. `[value]` below denotes an absent or server-returned value, never a fixture. Shared states on every width: loading skeleton/status; empty catalogue; unavailable salon/staff/service; no slots; server/network failure with Retry; expired session with Sign in; expired hold with explicit reselection.

## Desktop 1280/1440 px

```text
WHITE HEADER  GullyGroom                         My appointments / Account
BACK TO SALON       Services  —  Date & time  —  Review  —  Status
┌──────────────────────────────────────────────────┐ ┌──────────────────────────────┐
│ [ACTIVE STEP HEADING]                             │ │ YOUR APPOINTMENT             │
│ Services: multi-select compatible server offers  │ │ Salon [server name]          │
│   name · duration · from price · selected state   │ │ Services [selected only]     │
│ Preference: AUTO / ANY / FASTEST / eligible staff │ │ Staff [preference/assignment]│
│ Offers / group path when enabled                  │ │ Date / time [if selected]    │
│ [Find times]                                      │ │ Quote [only when returned]   │
│                                                  │ │ Deadline [if hold exists]    │
│ Schedule: date picker (IST) / returned slots      │ │ Relevant policy             │
│ [Review appointment]                             │ └──────────────────────────────┘
│ Review: quote breakdown / notes / group preview  │
│ [Hold & continue / Request appointment]          │
└──────────────────────────────────────────────────┘
```

Only the active step is visible; the block above depicts the component variants, not all steps simultaneously. The summary progressively discloses values. At 1024 px use a narrower summary; at 768 px stack it after the active form and before the final CTA. No sticky side panel should obscure errors or policy text.

## Mobile 320/360/390/430 px

```text
┌──────────────────────────────┐
│ ← Book appointment           │
│ Step 1 of 3  Services        │
│ Salon [name]                 │
│ [service card]               │
│ name / duration / from ₹     │
│ [selected service card]      │
│ Preference [select]          │
│ More: offers / group options │
│ Summary: selected items      │
│ [sticky Find times]          │
└──────────────────────────────┘
┌──────────────────────────────┐
│ ← Book appointment           │
│ Step 2 of 3  Date & time     │
│ Date [accessible input]      │
│ [returned slots, 2 cols*]   │
│ Assignment / quote per slot  │
│ No slots? Change date/staff  │
│ [sticky Review appointment]  │
└──────────────────────────────┘
┌──────────────────────────────┐
│ ← Book appointment           │
│ Step 3 of 3  Review          │
│ Salon / services / staff     │
│ Date and time / duration     │
│ Server price breakdown       │
│ Notes / group quote if used  │
│ Terms and deadline           │
│ [sticky Request or Hold CTA] │
└──────────────────────────────┘
┌──────────────────────────────┐
│ ← My appointments            │
│ [actual status heading]      │
│ Server status and deadline   │
│ [Pay / Check payment / View] │
└──────────────────────────────┘
```

`*` At 320 px use one slot column when labels or zoom need it; 360–430 px may use two when 44 px touch targets and readable prices fit. At 320 px test long names, 200% zoom, on-screen keyboard and safe-area overlap. At 390/430 px allow more whitespace, not new content. At 768 px use a single main column. At 1024/1280/1440 px preserve visual scan order and cap line length. The app bottom navigation should be suppressed only on approved booking routes so it does not compete with the fixed CTA. Loading/empty/error messages stay in the active content region with focus/announcement; the CTA is disabled until valid authoritative data exists.
