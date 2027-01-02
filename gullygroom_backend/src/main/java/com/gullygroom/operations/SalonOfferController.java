package com.gullygroom.operations;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class SalonOfferController {
    private final SalonAccess access;
    private final SalonOffers offers;
    private final JdbcTemplate db;
    SalonOfferController(SalonAccess access,SalonOffers offers,JdbcTemplate db) { this.access=access; this.offers=offers; this.db=db; }

    @GetMapping("/shops/{shop}/offers")
    List<Map<String,Object>> activeForCustomer(@PathVariable long shop) {
        return db.queryForList("""
            select code,name,kind,discount_bps,discount_paise,minimum_service_paise,weekday,local_start_minute,local_end_minute
            from salon_offers where shop=? and status='ACTIVE' and starts_at<=now() and ends_at>now()
              and budget_paise>reserved_paise+spent_paise order by created_at desc limit 30
            """,shop);
    }

    @GetMapping("/owner/shops/{shop}/offers")
    List<Map<String,Object>> ownerList(@PathVariable long shop) {
        access.owner(shop);
        return db.queryForList("select id,shop,code,name,kind,discount_bps,discount_paise,required_services,weekday,local_start_minute,local_end_minute,minimum_service_paise,budget_paise,reserved_paise,spent_paise,max_redemptions,starts_at,ends_at,status from salon_offers where shop=? order by created_at desc",shop);
    }

    @PostMapping("/owner/shops/{shop}/offers")
    Map<String,Object> create(@PathVariable long shop,@RequestBody SalonOffers.NewOffer offer) {
        long owner=access.owner(shop);
        return offers.create(shop,owner,offer);
    }

    @PutMapping("/owner/shops/{shop}/offers/{id}")
    Map<String,Object> update(@PathVariable long shop,@PathVariable long id,@RequestBody SalonOffers.NewOffer offer) {
        access.owner(shop);
        return offers.update(shop,id,offer);
    }

    @PutMapping("/owner/shops/{shop}/offers/{id}/status")
    @Transactional
    Map<String,Object> ownerStatus(@PathVariable long shop,@PathVariable long id,@RequestBody StatusUpdate update) {
        access.owner(shop);
        if(update==null || !Set.of("PAUSED","CLOSED").contains(update.status())) throw new IllegalArgumentException("Owners may pause or close an offer. Reactivation requires admin approval.");
        int changed=db.update("update salon_offers set status=?,updated_at=now() where id=? and shop=? and status<>'CLOSED'",update.status(),id,shop);
        if(changed==0) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Offer unavailable.");
        return db.queryForMap("select id,shop,code,name,kind,status,updated_at from salon_offers where id=?",id);
    }

    @GetMapping("/admin/salon-offers")
    @PreAuthorize("hasRole('ADMIN')")
    List<Map<String,Object>> adminList() {
        return db.queryForList("select id,shop,code,name,kind,discount_bps,discount_paise,budget_paise,reserved_paise,spent_paise,max_redemptions,status,created_at,approved_by from salon_offers order by created_at desc limit 500");
    }

    @PutMapping("/admin/salon-offers/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    Map<String,Object> status(@PathVariable long id,@RequestBody StatusUpdate update,@AuthenticationPrincipal Jwt jwt) {
        if(update==null || !Set.of("ACTIVE","PAUSED","CLOSED").contains(update.status()))
            throw new IllegalArgumentException("Invalid salon offer status.");
        int changed=db.update("update salon_offers set status=?,approved_by=?,updated_at=now() where id=? and status<>'CLOSED'",update.status(),Long.parseLong(jwt.getSubject()),id);
        if(changed==0) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Salon offer not found or closed.");
        return db.queryForMap("select id,shop,code,name,kind,status,approved_by,updated_at from salon_offers where id=?",id);
    }
    record StatusUpdate(String status) {}
}
