package com.gullygroom.operations;

import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/offers")
@PreAuthorize("hasRole('ADMIN')")
class OfferCampaignController {
    private final JdbcTemplate db;
    private final OfferCampaigns campaigns;
    OfferCampaignController(JdbcTemplate db,OfferCampaigns campaigns){this.db=db;this.campaigns=campaigns;}

    @GetMapping
    List<?> list(){return db.queryForList("select id,code,name,benefit,budget_paise,reserved_paise,spent_paise,starts_at,ends_at,max_redemptions,status,created_at from offer_campaigns order by created_at desc");}

    @PostMapping
    Object create(@RequestBody OfferCampaigns.NewCampaign c){
        long admin=Long.parseLong(org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName());
        return campaigns.create(c,admin);
    }

    record StatusUpdate(String status) {}

    @PutMapping("/{id}/status")
    @Transactional
    Object status(@PathVariable long id, @RequestBody StatusUpdate update) {
        if (update == null || !List.of("ACTIVE", "PAUSED", "CLOSED").contains(update.status()))
            throw new IllegalArgumentException("Invalid campaign status.");
        int changed = db.update("""
            update offer_campaigns set status=?,updated_at=now()
            where id=? and status<>'CLOSED'
            """, update.status(), id);
        if (changed == 0) throw new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.NOT_FOUND, "Campaign unavailable.");
        return db.queryForMap("select id,code,name,benefit,status,starts_at,ends_at from offer_campaigns where id=?",id);
    }
}
