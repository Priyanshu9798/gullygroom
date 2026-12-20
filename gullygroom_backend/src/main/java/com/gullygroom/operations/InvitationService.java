package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import com.gullygroom.notification.*;
import com.gullygroom.security.TokenCryptoService;
import jakarta.validation.constraints.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class InvitationService {

    record Invite(@NotBlank @Email @Size(max = 255) String email, @NotBlank @Size(max = 100) String name) {}

    record Answer(@NotBlank @Size(max = 256) String token, @Size(max = 100) String displayName) {
        @Override public String toString() { return "Answer[redacted]"; }
    }

    private final SalonAccess access;
    private final TokenCryptoService crypto;
    private final EmailSender sender;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Duration ttl;

    InvitationService(
        SalonAccess access,
        TokenCryptoService crypto,
        EmailSender sender,
        TransactionTemplate tx,
        Clock clock,
        @Value("${STAFF_INVITATION_TTL:48h}") Duration ttl
    ) {
        this.access = access;
        this.crypto = crypto;
        this.sender = sender;
        this.tx = tx;
        this.clock = clock;
        this.ttl = ttl;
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
            select id,email,status,expires_at,version from staff_invitations
            where membership and shop_id=? order by created_at desc
            """,
            shop
        );
    }

    void send(long shop, String address, UUID previous, Long version) {
        send(shop, address, previous, version, null);
    }

    List<Map<String, Object>> inbox() {
        return access.db.queryForList("""
            select i.id, s.name as salon, i.invited_name, i.expires_at
            from users u join staff_invitations i on lower(u.email)=i.email
            join shops s on s.id=i.shop_id
            where u.id=? and u.role='STAFF' and u.email_verified and u.account_status='ACTIVE'
            and i.membership and i.status='PENDING' and i.expires_at>?
            and s.status not in ('ARCHIVED','SUSPENDED') order by i.created_at desc
            """, access.actor(), Timestamp.from(clock.instant()));
    }

    void send(long shop, String address, UUID previous, Long version, String name) {
        access.owner(shop);
        limit();
        String token = crypto.generateOpaqueToken();
        // Domain separation prevents legacy account registration with a membership code.
        String hash = "membership:" + crypto.sha256Hex(token);
        var expiry = Timestamp.from(clock.instant().plus(ttl));
        String email = tx.execute(transaction -> {
            access.lock(shop);
            expire(shop);
            if (previous != null) {
                var row = access.one(
                    """
                    update staff_invitations set token_hash=?,expires_at=?,version=version+1,updated_at=now()
                    where membership and shop_id=? and id=? and status='PENDING' and version=? returning email
                    """,
                    hash,
                    expiry,
                    shop,
                    previous,
                    version
                );
                return (String) row.get("email");
            }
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
            access.db.update(
                """
                insert into staff_invitations(id,membership,shop_id,email,invited_by_user_id,token_hash,status,expires_at,invited_name)
                values(?,true,?,?,?,?,'PENDING',?,?)
                """,
                UUID.randomUUID(),
                shop,
                normalized,
                access.actor(),
                hash,
                expiry,
                name == null ? null : name.strip()
            );
            return normalized;
        });
        String text =
            "Register or sign in with this email as Staff on GullyGroom. Open Staff dashboard and enter this invitation code: " +
            token;
        try {
            if (
                sender
                    .send(new EmailMessage(email, "GullyGroom salon invitation", "<p>" + text + "</p>", text))
                    .accepted()
            ) return;
        } catch (RuntimeException unavailable) {
            // Do not propagate provider details or the email body.
        }
        throw new ServiceUnavailableException(
            "Invitation saved. Delivery failed. Use Resend to issue another code."
        );
    }

    void revoke(long shop, UUID id, long version) {
        access.owner(shop);
        limit();
        expire(shop);
        SalonAccess.changed(
            access.db.update(
                """
                update staff_invitations set status='REVOKED',revoked_at=now(),updated_at=now(),version=version+1
                where membership and shop_id=? and id=? and status='PENDING' and version=?
                """,
                shop,
                id,
                version
            )
        );
    }

    void answer(Answer answer, boolean accept) {
        limit();
        String hash = "membership:" + crypto.sha256Hex(answer.token.strip());
        long actor = access.actor();
        tx.executeWithoutResult(transaction -> {
            // Serialize accepts across shops before locking any invitation.
            var user = access.one("""
                select lower(email) as address from users where id=? and role='STAFF'
                and email_verified and account_status='ACTIVE' for update
                """, actor);
            var row = access.one(
                """
                select i.id,i.shop_id from staff_invitations i join users u on lower(u.email)=i.email
                join shops s on s.id=i.shop_id
                where i.membership and i.token_hash=? and i.status='PENDING' and i.expires_at>?
                and u.id=? and u.email_verified and u.account_status='ACTIVE'
                and s.status not in ('ARCHIVED','SUSPENDED') for update of i
                """,
                hash,
                Timestamp.from(clock.instant()),
                actor
            );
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
            }
            access.db.update(
                """
                update staff_invitations set status=?,accepted_user_id=?,accepted_at=?,version=version+1,updated_at=now()
                where id=?
                """,
                accept ? "ACCEPTED" : "DECLINED",
                accept ? actor : null,
                accept ? Timestamp.from(clock.instant()) : null,
                row.get("id")
            );
        });
    }
}
