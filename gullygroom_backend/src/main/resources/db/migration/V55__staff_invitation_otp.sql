-- Replace pending long-code membership invitations with six-digit, generation-bound OTPs.
-- Existing accepted memberships and completed invitation history remain intact.
alter table staff_invitations
 add column otp_generation bigint not null default 0,
 add column otp_issued_at timestamptz,
 add column otp_expires_at timestamptz,
 add column otp_failed_attempts integer not null default 0,
 add column otp_consumed_at timestamptz,
 add column legacy_invalidated_at timestamptz,
 add constraint staff_invitation_otp_generation check (otp_generation >= 0),
 add constraint staff_invitation_otp_attempts check (otp_failed_attempts between 0 and 5),
 add constraint staff_invitation_otp_window check
   (otp_expires_at is null or (otp_issued_at is not null and otp_expires_at <= expires_at
      and otp_expires_at > otp_issued_at));

update staff_invitations
set status='EXPIRED',legacy_invalidated_at=clock_timestamp(),updated_at=clock_timestamp(),
    version=version+1,token_hash='legacy-invalidated:' || id::text
where status='PENDING';

create index staff_invitation_recipient_pending
 on staff_invitations(email,expires_at) where membership and status='PENDING';
