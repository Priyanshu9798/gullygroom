package com.gullygroom.operations;

import com.gullygroom.security.TokenCryptoService;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Public confirmation flow: GET is read-only; POST disables promotional email only. */
@RestController
@RequestMapping("/api/v1/promotions/unsubscribe")
class PromotionalUnsubscribe {
    private final JdbcTemplate db;
    private final TokenCryptoService tokens;
    PromotionalUnsubscribe(JdbcTemplate db,TokenCryptoService tokens) { this.db=db; this.tokens=tokens; }

    record Token(String token) {}

    @GetMapping
    Map<String,Boolean> preview(@RequestParam String token) {
        // Do not reveal whether a recipient exists. A scanner cannot mutate consent with GET.
        return Map.of("confirmationRequired",true);
    }

    @PostMapping
    @Transactional
    Map<String,Boolean> confirm(@RequestBody Token request) {
        if (request == null || request.token() == null || !request.token().matches("[A-Za-z0-9_-]{43}"))
            return Map.of("received",true);
        var rows=db.queryForList("""
            select recipient from promotional_unsubscribe_tokens
            where token_hash=? and used_at is null and expires_at>now() for update
            """,tokens.sha256Hex(request.token()));
        if (!rows.isEmpty()) {
            long customer=((Number)rows.getFirst().get("recipient")).longValue();
            int changed=db.update("""
                update marketing_preferences set promotional_email=false,email_enabled_at=null,
                  updated_at=clock_timestamp() where recipient=? and promotional_email
                """,customer);
            if (changed==1) db.update("""
                insert into marketing_consent_changes(recipient,preference,enabled,policy_version,source)
                values(?,'promotional_email',false,'v1','EMAIL_UNSUBSCRIBE')
                """,customer);
            db.update("update promotional_unsubscribe_tokens set used_at=clock_timestamp() where token_hash=?",
                tokens.sha256Hex(request.token()));
        }
        return Map.of("received",true);
    }

    @Scheduled(fixedDelayString = "${PROMOTIONAL_TOKEN_CLEANUP_MS:86400000}")
    public void purgeExpiredTokens() {
        db.update("delete from promotional_unsubscribe_tokens where expires_at<now()-interval '30 days'");
    }
}
