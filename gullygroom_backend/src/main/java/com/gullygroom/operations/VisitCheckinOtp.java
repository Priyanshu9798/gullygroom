package com.gullygroom.operations;

import com.gullygroom.config.AuthProperties;
import com.gullygroom.notification.SmsMessage;
import com.gullygroom.notification.SmsSender;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Duration;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.web.server.ResponseStatusException;

@Service
class VisitCheckinOtp {
    private final JdbcTemplate db;
    private final SalonAccess access;
    private final SmsSender sms;
    private final AuthProperties.Otp policy;
    private final SecureRandom random = new SecureRandom();

    VisitCheckinOtp(JdbcTemplate db, SalonAccess access, SmsSender sms, AuthProperties properties) {
        this.db=db; this.access=access; this.sms=sms; this.policy=properties.otp();
    }

    @Transactional
    Map<String,Object> issue(UUID visit) {
        long customer = access.customer();
        var row = access.one("""
            select v.state,v.starts,s.grace_minutes,u.mobile_e164,u.mobile_verified
            from gg_visits v join shops s on s.id=v.shop join users u on u.id=v.customer
            where v.id=? and v.customer=? for update of v
            """, visit, customer);
        if (!"CONFIRMED".equals(row.get("state")) || !Boolean.TRUE.equals(row.get("mobile_verified")) || row.get("mobile_e164")==null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Verified phone and confirmed appointment required.");
        if (policy.hmacSecret()==null || policy.hmacSecret().isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Check-in verification is unavailable.");
        String code = "%06d".formatted(random.nextInt(1_000_000));
        int written = db.update("""
            insert into visit_checkin_otps(visit,code_hmac,expires,attempts,consumed_at,created)
            values(?,?,now()+(? * interval '1 second'),0,null,now())
            on conflict(visit) do update set code_hmac=excluded.code_hmac,expires=excluded.expires,attempts=0,consumed_at=null,created=now()
            where visit_checkin_otps.created < now()-(? * interval '1 second') or visit_checkin_otps.expires<now()
            """, visit, digest(visit,code), policy.ttlSeconds(), policy.resendCooldownSeconds());
        if (written!=1) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"A check-in code was sent recently.");
        sms.send(new SmsMessage((String)row.get("mobile_e164"),"visit-checkin-otp",Map.of("code",code),"Your GullyGroom check-in code is "+code+". It expires soon."));
        if (policy.returnDevOtpInResponse()) return Map.of("sent",true,"expiresInSeconds",policy.ttlSeconds(),"devCode",code);
        return Map.of("sent",true,"expiresInSeconds",policy.ttlSeconds());
    }

    @Transactional(propagation=Propagation.NOT_SUPPORTED)
    boolean verify(UUID visit, String code) {
        if (code==null || !code.matches("[0-9]{6}") || policy.hmacSecret()==null || policy.hmacSecret().isBlank())
            return false;
        String expected=digest(visit,code);
        var accepted=db.query("""
            update visit_checkin_otps set attempts=attempts+1,
                consumed_at=case when code_hmac=? then now() else consumed_at end
            where visit=? and expires>now() and attempts<? and consumed_at is null
            returning code_hmac=? as accepted
            """,rs->rs.next() && rs.getBoolean(1),expected,visit,policy.maxAttempts(),expected);
        return accepted;
    }

    private String digest(UUID visit,String code) {
        try {
            var mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(policy.hmacSecret().getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((visit+":"+code).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
