package com.gullygroom.operations;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/v1/admin/finance")
@PreAuthorize("hasRole('ADMIN')")
class SettlementAdminController {
    private final JdbcTemplate db;
    private final com.gullygroom.auth.mfa.AdminMfaService adminMfaService;

    SettlementAdminController(JdbcTemplate db) {
        this(db, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    SettlementAdminController(JdbcTemplate db, com.gullygroom.auth.mfa.AdminMfaService adminMfaService) {
        this.db = db;
        this.adminMfaService = adminMfaService;
    }

    @GetMapping("/settlements")
    List<Map<String,Object>> settlements(@RequestParam(defaultValue="100") int limit) {
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("limit must be 1..500");
        return db.queryForList("select s.visit,s.payment,s.amount_paise,s.status,s.transfer_id,s.failure_code,s.created,s.updated from settlement_items s order by s.created desc limit ?", limit);
    }

    @GetMapping("/disputes")
    List<Map<String,Object>> disputes(@RequestParam(defaultValue="100") int limit) {
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("limit must be 1..500");
        return db.queryForList("select provider_id,payment,visit,amount_paise,currency,status,respond_by,created,updated from payment_disputes order by updated desc limit ?", limit);
    }

    @GetMapping("/reconciliation")
    Map<String,Object> reconciliation() {
        return db.queryForMap("""
            select (select count(*) from visit_attempts a join gg_visits v on v.id=a.visit where a.status='CAPTURED' and v.payment_mode='FULL_ONLINE' and v.state='DONE') completed_captures,
                   (select count(*) from settlement_items where status in ('ELIGIBLE','QUEUED','PROCESSING','SETTLED','FAILED','REVERSED')) settlement_records,
                   (select count(*) from visit_refunds where status in ('QUEUED','PENDING','REVIEW')) pending_refunds,
                   (select count(*) from payment_disputes where status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED')) open_disputes,
                   (select count(*) from visit_attempts where status='REVIEW') payment_reviews,
                   (select count(*) from settlement_items where status='FAILED') settlement_failures
            """);
    }

    @GetMapping("/reconciliation/incidents")
    List<Map<String,Object>> incidents(@RequestParam(defaultValue="50") int limit,
                                       @RequestParam(defaultValue="0") long beforeId) {
        if (limit < 1 || limit > 100 || beforeId < 0)
            throw new IllegalArgumentException("limit must be 1..100 and beforeId nonnegative");
        return db.queryForList("""
            select i.id,i.visit,i.payment,i.kind,i.status,i.opened_at,i.resolved_at,i.resolved_by,
              exists(select 1 from settlement_items s where s.visit=i.visit) settlement_recorded,
              exists(select 1 from visit_refunds r where r.visit=i.visit
                and r.status in ('QUEUED','PENDING','REVIEW')) refund_blocks,
              exists(select 1 from payment_disputes d where d.visit=i.visit
                and d.status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED')) dispute_blocks
            from financial_reconciliation_incidents i
            where (?=0 or i.id<?) order by i.id desc limit ?
            """, beforeId,beforeId,limit);
    }

    @PostMapping("/reconciliation/incidents/{id}/resolve")
    @Transactional
    Map<String,Object> resolveIncident(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        if (id < 1) throw new IllegalArgumentException("id must be positive");
        if (adminMfaService == null) throw new IllegalStateException("Fresh MFA is required");
        adminMfaService.requireFreshMfa(jwt);
        long actor = Long.parseLong(jwt.getSubject());
        int changed = db.update("""
            update financial_reconciliation_incidents i
            set status='RESOLVED',resolved_at=clock_timestamp(),resolved_by=?
            where i.id=? and i.status='OPEN'
              and exists(select 1 from settlement_items s where s.visit=i.visit and s.payment=i.payment)
            """, actor,id);
        if (changed == 0) throw new ResponseStatusException(HttpStatus.CONFLICT,
            "Incident remains open until its authoritative settlement record is present");
        return Map.of("id",id,"status","RESOLVED");
    }

    @GetMapping("/settlement-policy")
    Map<String,Object> policy() { return db.queryForMap("select route_eligible,payouts_enabled,updated,updated_by from settlement_policy where singleton=true"); }

    @GetMapping("/ledger")
    List<Map<String,Object>> ledger(){return db.queryForList("""
        select account,
          coalesce(sum(amount_paise) filter(where side='DR'),0)::bigint debits_paise,
          coalesce(sum(amount_paise) filter(where side='CR'),0)::bigint credits_paise,
          (coalesce(sum(amount_paise) filter(where side='CR'),0)-coalesce(sum(amount_paise) filter(where side='DR'),0))::bigint net_credit_paise
        from financial_entries group by account order by account
        """);}

    @PostMapping("/settlements/reconcile")
    @Transactional
    Map<String,Object> reconcile(@AuthenticationPrincipal Jwt jwt) {
        if (adminMfaService != null) {
            adminMfaService.requireFreshMfa(jwt);
        }
        int added = db.update("""
            insert into settlement_items(visit,payment,amount_paise,idempotency_key,status)
            select v.id,v.payment,v.salon_amount_paise,'visit-settlement-'||v.id::text,'ELIGIBLE'
            from gg_visits v join visit_attempts a on a.visit=v.id and a.payment=v.payment and a.status='CAPTURED'
            where v.payment_mode='FULL_ONLINE' and v.state='DONE' and v.salon_amount_paise>0
              and not exists(select 1 from visit_refunds r where r.visit=v.id and r.status in ('QUEUED','PENDING','REVIEW'))
              and not exists(select 1 from payment_disputes d where d.visit=v.id and d.status in ('OPEN','UNDER_REVIEW','ACTION_REQUIRED'))
            on conflict(visit) do nothing
            """);
        return Map.of("eligibleAdded",added,"payoutExecutionEnabled",false);
    }

    @PutMapping("/settlement-policy")
    Map<String,Object> updatePolicy(@AuthenticationPrincipal Jwt jwt, @RequestBody PolicyUpdate update) {
        if (adminMfaService != null) {
            adminMfaService.requireFreshMfa(jwt);
        }
        long actor = Long.parseLong(jwt.getSubject());
        // Route payouts remain fail-closed until the live eligibility and acceptance gate is recorded externally.
        db.update("update settlement_policy set route_eligible=?,payouts_enabled=false,updated=now(),updated_by=? where singleton=true", update.routeEligible(), actor);
        return policy();
    }

    record PolicyUpdate(boolean routeEligible) {}
}
