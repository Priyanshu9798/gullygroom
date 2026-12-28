# Phase 10D.1 booking design proposal — approval requested

## Visual language and hierarchy

Use #FFFEFC page, white header/cards, #FFF9F5 secondary, #FFF5ED soft peach, #FFEEE2 selected, #F26322 brand accents, #C43F0C accessible actions and #A93408 hover. Text #242424/#66615C; borders #EDE9E5. Keep semantic status colors. Sans-serif for price, time, policy and form content; optional serif only for the opening title. The attached three-screen reference informs spacing and hierarchy; its sample people, amounts and calendar dates are not product data.

## Proposed step architecture

1. **Services and preference.** Salon name and readiness; compatible multi-select service rows showing server name, duration and “from” price where staff-dependent. Explain one barber for all services. Staff preference includes AUTO, ANY, FASTEST and eligible named staff; chair is not a user choice. Keep offers, repeat selection and the optional group path accessible. Primary action “Find times.”
2. **Date and time.** Date input/calendar in Asia/Kolkata and only server-returned slot cards, each with time, completion, assigned barber, chair and quoted amount. A horizontal date strip may be a convenience but must trigger one-day API queries and never imply unreturned availability. Changing services/staff/date/offers clears selected quote. No-availability state offers another date/preference. Primary action “Review appointment.”
3. **Review and submit.** Render server quote and pricing breakdown, applicable discounts/fee, online amount, salon amount if SPLIT, total customer liability, staff assignment, deadline terms and cancellation policy. Put optional notes and enabled group review here. For group booking require signed server preview before final submission. Instant flow action “Hold & continue”; manual flow “Request appointment.” Do not use “Confirm booking” before payment/approval.
4. **Status and payment.** After a successful POST, show the actual visit state and link to My appointments. REQUESTED: waiting for salon, with deadline. PAY: pay online through existing Razorpay handoff, then show verification pending until backend confirms. CONFIRMED: verified appointment, with visit details. EXPIRED/DECLINED/CANCELLED: accurate reason and safe next action. Existing list/detail routes remain the tracking source.

## Desktop and mobile

At 1024–1440 px, use a main content column and a 300–360 px contextual summary with salon, current selection, quote and deadline, without inventing missing fields. At 768 px, summary follows the active form. At 320–430 px, use a compact header, back action, current step, single-column cards and one sticky primary action above safe-area padding. The bottom app navigation should not compete with the booking CTA; route-specific hiding is proposed, not implemented. Keyboard focus, visible labels, live status announcements, 44 px primary touch targets, zoom/reflow and reduced-motion behavior require browser validation.

## Approval gates

Approve each service, schedule, review and status/payment layout before implementation. Approve whether HTTP mode should adopt the three explicit step URLs or retain one URL with internal progress; this is an API-neutral navigation decision but affects deep links and refresh recovery. Approve route-specific mobile navigation hiding. Any change to owner approval, pricing, cancellation, refund, group, authentication or backend contracts requires a separate business/architecture decision. No such change is proposed here.

## Subsequent approval and Phase 10D.2–10D.6 implementation

The subsequent user brief explicitly approved the four layout groups, internal step navigation, route-specific mobile navigation hiding, separate individual/group presentation and restrained motion. The live HTTP interface now uses transient internal steps while preserving the three route contracts. Connected and browser acceptance remain open. The earlier approval request above is historical.
