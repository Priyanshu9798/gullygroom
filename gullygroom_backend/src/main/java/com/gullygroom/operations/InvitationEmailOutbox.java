package com.gullygroom.operations;

import com.gullygroom.notification.EmailMessage;
import com.gullygroom.notification.EmailSender;
import com.gullygroom.notification.GullyGroomEmailTemplates;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Dedicated short-lived OTP delivery; provider calls occur outside database transactions. */
@Component
class InvitationEmailOutbox {
    private final JdbcTemplate db;
    private final EmailSender sender;
    private final InvitationOtpEnvelope envelope;
    @Value("${STAFF_INVITATION_EMAIL_BATCH:10}") int batch;
    @Value("${BOOKING_SITE_URL:https://gullygroom.anonymouschat.online}") String site;

    InvitationEmailOutbox(JdbcTemplate db,EmailSender sender,InvitationOtpEnvelope envelope) {
        this.db=db; this.sender=sender; this.envelope=envelope;
    }

    void queueOtp(UUID invitation,long generation,String event,String email,String otp,Timestamp expiry) {
        UUID job=UUID.randomUUID();
        var sealed=envelope.seal(job,invitation,generation,event,email,otp);
        db.update("""
            insert into staff_invitation_email_jobs
              (id,invitation,otp_generation,event,ciphertext,nonce,key_version,expires_at)
            values(?,?,?,?,?,?,?,?)
            """,job,invitation,generation,event,sealed.ciphertext(),sealed.nonce(),
            sealed.keyVersion(),expiry);
    }

    void queueAccepted(UUID invitation,long generation) {
        for (String event:new String[]{"STAFF_JOINED","OWNER_JOINED"})
            db.update("""
                insert into staff_invitation_email_jobs(id,invitation,otp_generation,event,expires_at)
                values(?,?,?,?,now()+interval '1 day') on conflict do nothing
                """,UUID.randomUUID(),invitation,generation,event);
    }

    void suppressOld(UUID invitation,long generation) {
        db.update("""
            update staff_invitation_email_jobs set status='SKIPPED',ciphertext=null,nonce=null,
              key_version=null,completed_at=clock_timestamp(),failure_class='SUPERSEDED'
            where invitation=? and otp_generation<? and event in ('INVITE','RESEND')
              and status='QUEUED'
            """,invitation,generation);
    }

    void suppressPending(UUID invitation) {
        db.update("""
            update staff_invitation_email_jobs set status='SKIPPED',ciphertext=null,nonce=null,
              key_version=null,completed_at=clock_timestamp(),failure_class='INVITATION_CLOSED'
            where invitation=? and event in ('INVITE','RESEND') and status='QUEUED'
            """,invitation);
    }

    void suppressRevokedForEmail(String email, UUID acceptedInvitation) {
        db.update("""
            update staff_invitation_email_jobs set status='SKIPPED',ciphertext=null,nonce=null,
              key_version=null,completed_at=clock_timestamp(),failure_class='INVITATION_CLOSED'
            where invitation in (select id from staff_invitations where membership and email=?
              and status='REVOKED' and id<>?) and event in ('INVITE','RESEND') and status='QUEUED'
            """,email,acceptedInvitation);
    }

    @Scheduled(fixedDelayString="${STAFF_INVITATION_EMAIL_POLL_MS:15000}")
    public void sendBatch() {
        recoverAndScrub();
        for (int i=0;i<Math.max(1,Math.min(batch,20)) && deliverOne();i++) { /* bounded */ }
    }

    boolean deliverOne() {
        UUID lease=UUID.randomUUID();
        var claims=db.queryForList("""
            update staff_invitation_email_jobs set status='SENDING',lease_id=?,
              lease_until=now()+interval '2 minutes',attempts=attempts+1
            where id=(select id from staff_invitation_email_jobs where status='QUEUED'
              and next_attempt_at<=now() and expires_at>now() and attempts<3
              order by next_attempt_at,id limit 1 for update skip locked)
            returning id,invitation,otp_generation,event,ciphertext,nonce,key_version,attempts,expires_at
            """,lease);
        if (claims.isEmpty()) return false;
        var job=claims.getFirst();
        UUID id=(UUID)job.get("id"), invitation=(UUID)job.get("invitation");
        String event=(String)job.get("event");
        boolean otpEvent=event.equals("INVITE") || event.equals("RESEND");
        long generation=((Number)job.get("otp_generation")).longValue();
        var recipients=db.queryForList("""
            select i.email,i.status,i.otp_generation,i.otp_expires_at,i.otp_failed_attempts,
              i.otp_consumed_at,i.expires_at,s.name salon,
              case when ?='OWNER_JOINED' then owner.email
                when ?='STAFF_JOINED' then staff.email else i.email end target_email
            from staff_invitations i join shops s on s.id=i.shop_id
            join users owner on owner.id=s.owner_user_id and owner.id=i.invited_by_user_id
              and owner.role='OWNER' and owner.account_status='ACTIVE'
            left join users staff on staff.id=i.accepted_user_id and staff.role='STAFF'
              and staff.account_status='ACTIVE' and staff.email_verified
              and lower(staff.email)=i.email
            where i.id=? and i.membership and i.role='STAFF' and s.status not in ('ARCHIVED','SUSPENDED')
              and ((? in ('INVITE','RESEND') and i.status='PENDING' and i.expires_at>now()
                and i.otp_generation=? and i.otp_expires_at>now() and i.otp_consumed_at is null
                and i.otp_failed_attempts<5)
                or (? in ('STAFF_JOINED','OWNER_JOINED') and i.status='ACCEPTED'
                and i.otp_generation=? and staff.id is not null
                and exists(select 1 from shop_staff t where t.shop_id=i.shop_id
                  and t.user_id=staff.id and t.status='ACTIVE')))
            """,event,event,invitation,event,generation,event,generation);
        if (recipients.isEmpty()) { finish(id,lease,"SKIPPED",null,"INELIGIBLE"); return true; }
        var row=recipients.getFirst();
        try {
            EmailMessage message;
            if (otpEvent) {
                String otp=envelope.open(id,invitation,generation,event,(String)row.get("email"),
                    (byte[])job.get("nonce"),(byte[])job.get("ciphertext"),
                    ((Number)job.get("key_version")).intValue());
                message=GullyGroomEmailTemplates.staffInvitation((String)row.get("target_email"),
                    (String)row.get("salon"),otp,site.replaceAll("/+$","")+
                    "/staff/dashboard?invitation="+invitation,
                    time(row.get("otp_expires_at")),time(row.get("expires_at")),event.equals("RESEND"));
            } else {
                boolean owner=event.equals("OWNER_JOINED");
                message=GullyGroomEmailTemplates.message((String)row.get("target_email"),
                    "GullyGroom team invitation accepted",owner ? "A team member joined your salon" :
                    "You've joined the team",owner ? "An invited staff member joined "+row.get("salon")+"." :
                    "Your invitation to "+row.get("salon")+" was accepted.",
                    "Open GullyGroom",site.replaceAll("/+$","")+
                        (owner ? "/owner/staff" : "/staff/dashboard"));
            }
            var result=sender.send(message);
            if (result.accepted()) finish(id,lease,"ACCEPTED",result.providerMessageId(),null);
            else if (((Number)job.get("attempts")).intValue()<3 &&
                    ((Timestamp)job.get("expires_at")).toInstant().isAfter(java.time.Instant.now()))
                db.update("""
                    update staff_invitation_email_jobs set status='QUEUED',lease_id=null,lease_until=null,
                      next_attempt_at=now()+interval '30 seconds'*attempts,failure_class='REJECTED'
                    where id=? and lease_id=?
                    """,id,lease);
            else finish(id,lease,"FAILED",null,"REJECTED");
        } catch (RuntimeException uncertain) {
            // The provider may have accepted before a timeout or interruption. Never blind-retry.
            finish(id,lease,"REVIEW",null,"UNKNOWN_OUTCOME");
        }
        return true;
    }

    private void finish(UUID id,UUID lease,String status,String provider,String classification) {
        db.update("""
            update staff_invitation_email_jobs set status=?,provider_id=?,failure_class=?,
              ciphertext=null,nonce=null,key_version=null,lease_id=null,lease_until=null,
              completed_at=clock_timestamp() where id=? and lease_id=?
            """,status,provider,classification,id,lease);
    }

    @Scheduled(fixedDelayString="${STAFF_INVITATION_EMAIL_CLEANUP_MS:60000}")
    public void recoverAndScrub() {
        db.update("""
            update staff_invitation_email_jobs set status='REVIEW',ciphertext=null,nonce=null,
              key_version=null,lease_id=null,lease_until=null,completed_at=clock_timestamp(),
              failure_class='LEASE_EXPIRED'
            where id in (select id from staff_invitation_email_jobs where status='SENDING'
              and lease_until<now() order by lease_until limit 100)
            """);
        db.update("""
            update staff_invitation_email_jobs j set status='SKIPPED',ciphertext=null,nonce=null,
              key_version=null,completed_at=clock_timestamp(),failure_class='EXPIRED_OR_OBSOLETE'
            where j.id in (select x.id from staff_invitation_email_jobs x
              join staff_invitations i on i.id=x.invitation
              where x.status='QUEUED' and (x.expires_at<=now() or
                (x.event in ('INVITE','RESEND') and (i.status<>'PENDING' or
                  i.otp_generation<>x.otp_generation or i.otp_expires_at<=now()
                  or i.otp_failed_attempts>=5 or i.otp_consumed_at is not null)))
              order by x.created_at limit 100)
            """);
    }

    private static String time(Object value) {
        return DateTimeFormatter.ofPattern("dd MMM uuuu, hh:mm a z")
            .withZone(ZoneId.of("Asia/Kolkata")).format(((Timestamp)value).toInstant());
    }
}
