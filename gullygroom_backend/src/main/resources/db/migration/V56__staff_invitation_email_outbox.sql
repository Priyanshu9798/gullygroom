-- Dedicated short-lived encrypted invitation delivery; no OTP in generic inbox payloads.
create table staff_invitation_email_jobs (
 id uuid primary key,
 invitation uuid not null references staff_invitations(id),
 otp_generation bigint not null check (otp_generation >= 1),
 event text not null check (event in ('INVITE','RESEND','STAFF_JOINED','OWNER_JOINED')),
 ciphertext bytea,
 nonce bytea,
 key_version integer,
 status text not null default 'QUEUED' check
   (status in ('QUEUED','SENDING','ACCEPTED','FAILED','REVIEW','SKIPPED')),
 attempts integer not null default 0 check (attempts between 0 and 3),
 next_attempt_at timestamptz not null default now(),
 lease_id uuid,
 lease_until timestamptz,
 failure_class text,
 provider_id text,
 created_at timestamptz not null default clock_timestamp(),
 expires_at timestamptz not null,
 completed_at timestamptz,
 unique(invitation,otp_generation,event),
 check ((event in ('INVITE','RESEND') and ((ciphertext is not null and octet_length(nonce)=12
    and key_version is not null) or (status in ('ACCEPTED','FAILED','REVIEW','SKIPPED')
    and ciphertext is null and nonce is null and key_version is null))) or
    (event in ('STAFF_JOINED','OWNER_JOINED') and ciphertext is null and nonce is null
    and key_version is null))
);
create index staff_invitation_email_due on staff_invitation_email_jobs(next_attempt_at,id)
 where status in ('QUEUED','SENDING');
create index staff_invitation_email_expiry on staff_invitation_email_jobs(expires_at)
 where ciphertext is not null;
