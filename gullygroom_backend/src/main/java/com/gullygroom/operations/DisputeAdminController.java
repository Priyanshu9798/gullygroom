package com.gullygroom.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/finance/disputes")
@PreAuthorize("hasRole('ADMIN')")
class DisputeAdminController {
    record Triage(@NotBlank @Size(max=2000) String note, boolean actionRequired) {}
    private final JdbcTemplate db;
    private final com.gullygroom.auth.mfa.AdminMfaService adminMfaService;
    DisputeAdminController(JdbcTemplate db) {
        this(db, null);
    }
    @org.springframework.beans.factory.annotation.Autowired
    DisputeAdminController(JdbcTemplate db, com.gullygroom.auth.mfa.AdminMfaService adminMfaService) {
        this.db = db;
        this.adminMfaService = adminMfaService;
    }

    @PostMapping("/{providerId}/triage")
    @Transactional
    Map<String,Object> triage(@PathVariable String providerId, @AuthenticationPrincipal Jwt jwt,
                              @Valid @RequestBody Triage triage) {
        if (adminMfaService != null) {
            adminMfaService.requireFreshMfa(jwt);
        }
        long actor=Long.parseLong(jwt.getSubject());
        String status=triage.actionRequired()?"ACTION_REQUIRED":"UNDER_REVIEW";
        var rows=db.queryForList("select provider_id from payment_disputes where provider_id=? for update",providerId);
        if(rows.isEmpty()) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Dispute not found.");
        db.update("update payment_disputes set status=?,updated=now() where provider_id=? and status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED')",status,providerId);
        db.update("insert into payment_dispute_events(provider_id,event_id,status,actor_user_id,detail) values(?,?,?,?,?)",
            providerId,"admin:"+java.util.UUID.randomUUID(),status,actor,triage.note().strip());
        return db.queryForMap("select provider_id,payment,visit,amount_paise,currency,status,respond_by,created,updated from payment_disputes where provider_id=?",providerId);
    }
}
