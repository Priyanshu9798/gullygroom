package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import com.gullygroom.security.TokenCryptoService;
import jakarta.validation.constraints.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class InvitationService {

    record Invite(@NotBlank @Email @Size(max = 255) String email, @NotBlank @Size(max = 100) String name) {}

    record Answer(@NotNull UUID invitation,@NotBlank @Pattern(regexp="[0-9]{6}") String otp,
                  @Size(max=100) String displayName) {
        @Override public String toString() { return "Answer[redacted]"; }
    }

    private final SalonAccess access;
    private final TokenCryptoService crypto;
    private final InvitationEmailOutbox outbox;
    private final TransactionTemplate tx;
    private final Clock clock;

    InvitationService(
        SalonAccess access,
        TokenCryptoService crypto,
        InvitationEmailOutbox outbox,
        TransactionTemplate tx,
        Clock clock
    ) {
        this.access = access;
        this.crypto = crypto;
        this.outbox = outbox;
        this.tx = tx;
        this.clock = clock;
    }

    // Count failed attempts too. This statement commits independently before token lookup.
    private void limit() {
        int attempts = access.db.queryForObject(
            """
            insert into invitation_limits values(?,now(),1)
            on conflict(user_id) do update set
            attempts=case when invitation_limits.window_start<=now()-interval '10 minutes' then 1 else invitation_limits.attempts+1 end,
            window_start=case when invitation_limits.window_start<=now()-interval '10 minutes' then now() else invitation_limits.window_start end
            returning attempts
            """,
            Integer.class,
            access.actor()
        );
        if (attempts > 20) throw new RateLimitExceededException(
            600,
            "Too many invitation attempts. Try later."
        );
    }

    private void expire(long shop) {
        access.db.update(
            """
            update staff_invitations set status='EXPIRED',updated_at=now(),version=version+1
            where membership and shop_id=? and status='PENDING' and expires_at<=?
            """,
            shop,
            Timestamp.from(clock.instant())
        );
    }

    List<Map<String, Object>> list(long shop) {
        access.owner(shop);
        expire(shop);
        return access.db.queryForList(
            """
            select i.id,i.email,i.status,i.expires_at,i.version,
              i.legacy_invalidated_at is not null reissue_required,
              (select j.status from staff_invitation_email_jobs j where j.invitation=i.id
                and j.event in ('INVITE','RESEND') order by j.otp_generation desc limit 1) delivery_status
            from staff_invitations i
            where i.membership and i.shop_id=? order by i.created_at desc
            """,
            shop
        );
    }

    UUID send(long shop, String address, UUID previous, Long version) {
        return send(shop, address, previous, version, null);
    }

    List<Map<String, Object>> inbox() {
        access.staff();
        return access.db.queryForList("""
            select i.id, s.name as salon, i.invited_name, i.expires_at,i.otp_expires_at
            from users u join staff_invitations i on lower(u.email)=i.email
            join shops s on s.id=i.shop_id
            join users owner on owner.id=s.owner_user_id and owner.id=i.invited_by_user_id
            where u.id=? and u.role='STAFF' and u.email_verified and u.account_status='ACTIVE'
            and owner.role='OWNER' and owner.account_status='ACTIVE'
            and i.membership and i.status='PENDING' and i.expires_at>?
            and s.status not in ('ARCHIVED','SUSPENDED') order by i.created_at desc
            """, access.actor(), Timestamp.from(clock.instant()));
    }

    UUID send(long shop, String address, UUID previous, Long version, String name) {
        access.owner(shop);
        limit();
        return tx.execute(transaction -> {
            access.lock(shop);
            expire(shop);
            Instant now=clock.instant();
            if (previous != null) {
                var row=access.one("""
                    select email,otp_generation,otp_issued_at,expires_at from staff_invitations
                    where membership and shop_id=? and id=? and status='PENDING' and version=? for update
                    """,shop,previous,version);
                cooldown(row.get("otp_issued_at"),now);
                return issue(previous,shop,(String)row.get("email"),
                    ((Number)row.get("otp_generation")).longValue()+1,
                    ((Timestamp)row.get("expires_at")).toInstant(),"RESEND",now);
            }
            return create(shop,address,name,now);
        });
    }

    private UUID create(long shop,String address,String name,Instant now) {
            if (address==null || address.isBlank()) throw new IllegalArgumentException("Recipient email required");
            String normalized = address.strip().toLowerCase(Locale.ROOT);
            if (
                access.exists(
                    """
                    select 1 from shop_staff t join users u on t.user_id=u.id
                    where shop_id=? and t.status<>'ARCHIVED' and lower(u.email)=?
                    """,
                    shop,
                    normalized
                )
            ) throw new ConflictException("Already on this team.");
            UUID id=UUID.randomUUID();
            Instant expiry=now.plus(Duration.ofHours(48));
            Instant otpExpiry=now.plus(Duration.ofMinutes(10));
            String otp=crypto.generateNumericOtp(6);
            String hash="otp:"+crypto.hmacStaffInvitationOtp(id,1,shop,normalized,otp);
            access.db.update("""
                insert into staff_invitations(id,membership,shop_id,email,invited_by_user_id,token_hash,
                  status,expires_at,invited_name,otp_generation,otp_issued_at,otp_expires_at)
                values(?,true,?,?,?,?,'PENDING',?,?,1,?,?)
                """,id,shop,normalized,access.actor(),hash,Timestamp.from(expiry),
                name==null?null:name.strip(),Timestamp.from(now),Timestamp.from(otpExpiry));
            outbox.queueOtp(id,1,"INVITE",normalized,otp,Timestamp.from(otpExpiry));
            return id;
    }

    private void cooldown(Object issued, Instant now) {
        if (issued instanceof Timestamp timestamp && timestamp.toInstant().plusSeconds(60).isAfter(now))
            throw new RateLimitExceededException(60, "Wait before requesting another invitation code.");
    }

    private UUID issue(UUID id,long shop,String email,long generation,Instant invitationExpiry,
                       String event,Instant now) {
        String otp=crypto.generateNumericOtp(6);
        Instant otpExpiry=now.plus(Duration.ofMinutes(10));
        if (otpExpiry.isAfter(invitationExpiry)) otpExpiry=invitationExpiry;
        if (!otpExpiry.isAfter(now)) throw new ResourceNotFoundException("Invitation expired.");
        String verifier="otp:"+crypto.hmacStaffInvitationOtp(id,generation,shop,email,otp);
        SalonAccess.changed(access.db.update("""
            update staff_invitations set token_hash=?,otp_generation=?,otp_issued_at=?,
              otp_expires_at=?,otp_failed_attempts=0,otp_consumed_at=null,
              updated_at=clock_timestamp(),version=version+1 where id=? and status='PENDING'
            """,verifier,generation,Timestamp.from(now),Timestamp.from(otpExpiry),id));
        outbox.suppressOld(id,generation);
        outbox.queueOtp(id,generation,event,email,otp,Timestamp.from(otpExpiry));
        return id;
    }

    UUID resendOwn(UUID id) {
        limit();
        return tx.execute(t -> {
            long actor=access.actor();
            var user=access.one("""
                select lower(email) email from users where id=? and role='STAFF'
                  and email_verified and account_status='ACTIVE' for update
                """,actor);
            var row=access.one("""
                select i.shop_id,i.email,i.otp_generation,i.otp_issued_at,i.expires_at
                from staff_invitations i join shops s on s.id=i.shop_id
                join users owner on owner.id=s.owner_user_id and owner.id=i.invited_by_user_id
                where i.id=? and i.membership and i.status='PENDING' and i.expires_at>?
                  and i.email=? and s.status not in ('ARCHIVED','SUSPENDED')
                  and owner.role='OWNER' and owner.account_status='ACTIVE' for update of i
                """,id,Timestamp.from(clock.instant()),user.get("email"));
            Instant now=clock.instant();
            cooldown(row.get("otp_issued_at"),now);
            return issue(id,((Number)row.get("shop_id")).longValue(),(String)row.get("email"),
                ((Number)row.get("otp_generation")).longValue()+1,
                ((Timestamp)row.get("expires_at")).toInstant(),"RESEND",now);
        });
    }

    UUID reissue(long shop, UUID legacy, long version) {
        access.owner(shop);
        limit();
        return tx.execute(t -> {
            access.lock(shop);
            var row=access.one("""
                select email,invited_name from staff_invitations where id=? and shop_id=?
                  and membership and status='EXPIRED' and legacy_invalidated_at is not null
                  and version=? for update
                """,legacy,shop,version);
            return create(shop,(String)row.get("email"),(String)row.get("invited_name"),clock.instant());
        });
    }

    void revoke(long shop, UUID id, long version) {
        access.owner(shop);
        limit();
        tx.executeWithoutResult(t -> {
            access.lock(shop);
            expire(shop);
            SalonAccess.changed(access.db.update(
                """
                update staff_invitations set status='REVOKED',revoked_at=now(),updated_at=now(),version=version+1
                where membership and shop_id=? and id=? and status='PENDING' and version=?
                """,
                shop,
                id,
                version
            ));
            outbox.suppressPending(id);
        });
    }

    void answer(Answer answer, boolean accept) {
        limit();
        long actor = access.actor();
        boolean valid=Boolean.TRUE.equals(tx.execute(transaction -> {
            // Serialize accepts across shops before locking any invitation.
            var user = access.one("""
                select lower(email) as address from users where id=? and role='STAFF'
                and email_verified and account_status='ACTIVE' for update
                """, actor);
            var row = access.one(
                """
                select i.id,i.shop_id,i.email,i.otp_generation,i.otp_failed_attempts
                from staff_invitations i
                join shops s on s.id=i.shop_id
                join users owner on owner.id=s.owner_user_id and owner.id=i.invited_by_user_id
                where i.id=? and i.membership and i.status='PENDING' and i.expires_at>?
                and i.otp_expires_at>? and i.otp_consumed_at is null
                and i.email=? and s.status not in ('ARCHIVED','SUSPENDED')
                and owner.role='OWNER' and owner.account_status='ACTIVE' for update of i
                """,
                answer.invitation(),
                Timestamp.from(clock.instant()),
                Timestamp.from(clock.instant()),
                user.get("address")
            );
            int failures=((Number)row.get("otp_failed_attempts")).intValue();
            if (failures>=5) return false;
            long shop=((Number)row.get("shop_id")).longValue();
            long generation=((Number)row.get("otp_generation")).longValue();
            String expected="otp:"+crypto.hmacStaffInvitationOtp(answer.invitation(),generation,shop,
                (String)row.get("email"),answer.otp());
            String stored=access.db.queryForObject("select token_hash from staff_invitations where id=?",
                String.class,answer.invitation());
            if (!crypto.constantTimeEquals(expected,stored)) {
                access.db.update("update staff_invitations set otp_failed_attempts=otp_failed_attempts+1 where id=?",
                    answer.invitation());
                if (failures==4) outbox.suppressPending(answer.invitation());
                return false;
            }
            if (accept) {
                if (access.exists("select 1 from shop_staff where user_id=? and status<>'ARCHIVED'", actor))
                    throw new ConflictException("Leave your current salon before joining another.");
                if (
                    answer.displayName == null || answer.displayName.isBlank()
                ) throw new BusinessRuleException("Display name required.");
                access.db.update(
                    "insert into shop_staff(shop_id,user_id,display_name) values(?,?,?)",
                    row.get("shop_id"),
                    actor,
                    answer.displayName.strip()
                );
                access.db.update("""
                    update staff_invitations set status='REVOKED', revoked_at=now(),
                    updated_at=now(), version=version+1 where membership and status='PENDING'
                    and email=? and id<>?
                    """, user.get("address"), row.get("id"));
                outbox.suppressRevokedForEmail((String)user.get("address"),answer.invitation());
                outbox.queueAccepted(answer.invitation(),generation);
            }
            access.db.update(
                """
                update staff_invitations set status=?,accepted_user_id=?,accepted_at=?,
                  otp_consumed_at=clock_timestamp(),version=version+1,updated_at=now()
                where id=?
                """,
                accept ? "ACCEPTED" : "DECLINED",
                accept ? actor : null,
                accept ? Timestamp.from(clock.instant()) : null,
                row.get("id")
            );
            outbox.suppressPending(answer.invitation());
            return true;
        }));
        if (!valid) throw new ResourceNotFoundException("Invitation code invalid or unavailable.");
    }
}
