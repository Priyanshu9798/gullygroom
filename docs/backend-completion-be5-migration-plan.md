# BE.5 migration and rollout plan

V55 and V56 are new, **unapplied** source migrations after prepared V52–V54. Do not change previously applied migrations. Execute on disposable PostgreSQL with representative synthetic legacy invitations before any rollout.

## V55 invitation state

V55 adds OTP generation, issue/expiry, failed-attempt, consumption, and legacy-invalidation columns to `staff_invitations`, with nonnegative generation, five-attempt ceiling, and expiry-window checks. It marks all PENDING pre-migration rows EXPIRED and replaces each `token_hash` with a unique `legacy-invalidated:<UUID>` marker, which fits the existing 128-character column. This includes old membership invitations and the separate legacy public account-provisioning invitation purpose; leaving the latter live would preserve a credential from the removed public route. ACCEPTED, DECLINED, REVOKED, and already EXPIRED history, plus active `shop_staff`, are untouched. The pending-recipient index matches canonical `email` equality, membership, pending status, and expiry lookups. Only legacy-invalidated membership rows expose `reissue_required`; owner reissue creates a new UUID and 48-hour lifetime. No automatic reissue or bulk email occurs.

## V56 delivery state

V56 creates a dedicated `staff_invitation_email_jobs` table with a foreign key to invitation, unique `(invitation, otp_generation, event)`, bounded attempts, state, claim lease, expiry, and payload constraints. OTP events require ciphertext, 12-byte nonce and key version until a terminal scrub; acceptance events contain no OTP payload. Due/expiry indexes support bounded claim and cleanup. No general notification table or new infrastructure is introduced.

## Disposable verification before deployment

Run V52–V56 in order on a fresh synthetic database; then migrate a synthetic pre-V55 fixture containing pending membership, pending legacy public, accepted, declined, revoked, and expired rows. Verify pending rows become unusable with unique markers, history and memberships remain, and owner reissue is authorized. Verify case-normalized pending uniqueness, concurrent resend/accept, outbox rollback, worker claims, expiry cleanup, and schema constraints. The current laptop has not run Flyway, compilation, or tests. Provision the distinct delivery key before starting a runtime that includes V56; test key rotation and REVIEW handling. Record migration duration and rollback procedure before hosted change approval.
