# Phase 05 — Walk-in privacy and reconciliation

## Boundary

WalkIn.jsx binds a mounted form to the API queue scope and numeric salon ID. Switching the scope remounts the form. Scope separates normal UI queues. Any same-origin script or person with browser storage access can inspect local drafts. No browser-side encryption or secrecy of namespace keys is assumed.

| Data | Retention |
|---|---|
| Guest name and optional phone | Live form and pending React state only. Sent to the authorized booking endpoint. Leaving, switching identity or signing out unmounts the form. A cold reload requires re-entry |
| Local draft | Random idempotency UUID, creation time, original offline flag, settlement method category, numeric shop, staff, chair and service IDs, SPECIFIC mode and ISO start. No payment credentials, tokens, free text, phone or name |
| Old queue | Startup sanitizer rebuilds each recoverable item from an allowlist and drops legacy contact fields. Legacy drafts without creation time receive a timestamp on upgrade. Invalid entries are removed with a warning. No raw backup |
| Expiry | 24 hours from creation, removed at sanitization on app or queue startup. A loaded stale entry is blocked on send. No background expiration while the device is off |
| Quota or storage denial | Warn and retain active new work in memory. Storage access must succeed to sanitize old records. With denied access, clear legacy site data on a trusted device after checking outstanding visits |

**Release consideration.** Before replacing older clients, reconcile their outstanding queues on trusted devices. The old client may already have persisted names and phones. Updating removes those fields and requires re-entry. Existing backups, other devices and running old tabs cannot be sanitized remotely. Staff must avoid shared browser profiles. Draft service, time and settlement metadata can still be sensitive even without contact data.

## Recovery

1. Enter the actual future salon-local time. The current salon workflow uses Asia/Kolkata. Store the UTC instant and show IST on recovery.
2. A connected submit sends immediately. A reconnect retries independently eligible in-memory rows. A conflict does not stop the batch. Reloaded drafts never fabricate a customer identity. Use Review and retry to restore their operational details.
3. Check history before retrying an uncertain result. Retryable network, 408, 429 and server errors wait for another reconnect or explicit review. Other rejections require review. A past start needs a new agreed valid time. An unavailable assignment requires checking the calendar before a new entry.
4. Re-enter the original identity for an unchanged request. The UUID stays stable. A duplicate identical request can resolve to its prior result. An altered payload cannot override a committed reservation. Confirm acceptance or explicitly discard the local copy after checking the calendar.

There is no automatic backdating, background worker or cross-tab locking. Simultaneous edits in multiple tabs can lose a draft. Do not use this queue to reconstruct historical attendance. No durable offline customer contact recovery is promised.
