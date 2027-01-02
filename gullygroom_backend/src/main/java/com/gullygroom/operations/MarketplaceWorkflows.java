package com.gullygroom.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class MarketplaceWorkflows {
    private final SalonAccess a;
    MarketplaceWorkflows(SalonAccess a) { this.a = a; }

    record AddressInput(@NotBlank @Size(max=40) String label, @NotBlank @Size(max=200) String addressLine1,
        @Size(max=200) String addressLine2, @NotBlank @Size(max=100) String locality,
        @NotBlank @Size(max=100) String city, @NotBlank @Size(max=100) String state,
        @NotBlank @Size(max=12) String postalCode, @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @DecimalMin("-180") @DecimalMax("180") Double longitude, boolean isDefault) {}
    record PreferencesInput(@NotNull Map<String,Object> preferences) {}
    record WaitlistInput(@NotNull UUID clientRequestId, @Positive long shopId, @Positive long serviceId,
        Long staffId, @NotNull java.time.Instant startsAfter, @NotNull java.time.Instant endsBefore) {}
    record ReportInput(@NotNull String category, @NotBlank @Size(max=3000) String description) {}
    record AppealInput(@NotBlank @Size(max=120) String subject, @NotBlank @Size(max=5000) String explanation) {}

    @GetMapping("/users/me/addresses")
    List<Map<String,Object>> addresses() {
        long customer=a.customer();
        return a.db.queryForList("select id,label,address_line_1,address_line_2,locality,city,state,postal_code,latitude,longitude,is_default,created_at,updated_at from user_addresses where user_id=? order by is_default desc,id",customer);
    }
    @PostMapping("/users/me/addresses") @ResponseStatus(HttpStatus.CREATED) @Transactional
    Map<String,Object> addAddress(@Valid @RequestBody AddressInput x) {
        long customer=a.customer();
        if (x.isDefault()) a.db.update("update user_addresses set is_default=false,updated_at=clock_timestamp() where user_id=?",customer);
        return a.db.queryForMap("insert into user_addresses(user_id,label,address_line_1,address_line_2,locality,city,state,postal_code,latitude,longitude,is_default) values(?,?,?,?,?,?,?,?,?,?,?) returning id,label,address_line_1,address_line_2,locality,city,state,postal_code,latitude,longitude,is_default,created_at,updated_at",customer,x.label().strip(),x.addressLine1().strip(),blank(x.addressLine2()),x.locality().strip(),x.city().strip(),x.state().strip(),x.postalCode().strip(),x.latitude(),x.longitude(),x.isDefault());
    }
    @PutMapping("/users/me/addresses/{id}") @Transactional
    Map<String,Object> updateAddress(@PathVariable long id,@Valid @RequestBody AddressInput x) {
        long customer=a.customer();
        if(x.isDefault()) a.db.update("update user_addresses set is_default=false,updated_at=clock_timestamp() where user_id=?",customer);
        int n=a.db.update("update user_addresses set label=?,address_line_1=?,address_line_2=?,locality=?,city=?,state=?,postal_code=?,latitude=?,longitude=?,is_default=?,updated_at=clock_timestamp() where id=? and user_id=?",x.label().strip(),x.addressLine1().strip(),blank(x.addressLine2()),x.locality().strip(),x.city().strip(),x.state().strip(),x.postalCode().strip(),x.latitude(),x.longitude(),x.isDefault(),id,customer);
        SalonAccess.changed(n);
        return a.one("select id,label,address_line_1,address_line_2,locality,city,state,postal_code,latitude,longitude,is_default,created_at,updated_at from user_addresses where id=? and user_id=?",id,customer);
    }
    @DeleteMapping("/users/me/addresses/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAddress(@PathVariable long id) { SalonAccess.changed(a.db.update("delete from user_addresses where id=? and user_id=?",id,a.customer())); }

    @GetMapping("/users/me/grooming-preferences")
    Map<String,Object> preferences() { return a.one("select grooming_preferences from user_profiles where user_id=?",a.customer()); }
    @PutMapping("/users/me/grooming-preferences") @Transactional
    Map<String,Object> preferences(@Valid @RequestBody PreferencesInput x) {
        long customer=a.customer();
        if(x.preferences().size()>30 || x.preferences().toString().length()>3500) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Preferences are too large.");
        int n=a.db.update("update user_profiles set grooming_preferences=?::jsonb,updated_at=clock_timestamp() where user_id=?",new tools.jackson.databind.ObjectMapper().valueToTree(x.preferences()).toString(),customer);
        SalonAccess.changed(n); return preferences();
    }

    @PostMapping("/users/me/waitlist") @ResponseStatus(HttpStatus.CREATED) @Transactional
    Map<String,Object> joinWaitlist(@Valid @RequestBody WaitlistInput x) {
        long customer=a.customer();
        if(!x.endsBefore().isAfter(x.startsAfter()) || x.endsBefore().isAfter(java.time.Instant.now().plus(java.time.Duration.ofDays(60)))) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a valid availability window within 60 days.");
        if(!a.exists("select 1 from shops s join shop_services v on v.shop_id=s.id where s.id=? and s.status='ACTIVE' and v.id=? and v.status='ACTIVE'",x.shopId(),x.serviceId())) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND,"Service unavailable.");
        if(x.staffId()!=null && !a.exists("select 1 from shop_staff where shop_id=? and id=? and status='ACTIVE' and bookable",x.shopId(),x.staffId())) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND,"Staff unavailable.");
        UUID id=UUID.randomUUID();
        a.db.update("insert into booking_waitlist(id,customer,shop,service,staff,starts_after,ends_before,status,client_request_id) values(?,?,?,?,?,?,?,'ACTIVE',?) on conflict(customer,client_request_id) do nothing",id,customer,x.shopId(),x.serviceId(),x.staffId(),java.sql.Timestamp.from(x.startsAfter()),java.sql.Timestamp.from(x.endsBefore()),x.clientRequestId());
        return a.one("select id,shop,service,staff,starts_after,ends_before,status,created_at from booking_waitlist where customer=? and client_request_id=?",customer,x.clientRequestId());
    }
    @GetMapping("/users/me/waitlist") List<Map<String,Object>> waitlist(){return a.db.queryForList("select id,shop,service,staff,starts_after,ends_before,status,created_at,updated_at from booking_waitlist where customer=? order by created_at desc",a.customer());}
    @DeleteMapping("/users/me/waitlist/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void leaveWaitlist(@PathVariable UUID id){SalonAccess.changed(a.db.update("update booking_waitlist set status='CANCELLED',updated_at=clock_timestamp() where id=? and customer=? and status='ACTIVE'",id,a.customer()));}

    @PostMapping("/shops/{shop}/reports") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> report(@PathVariable long shop,@Valid @RequestBody ReportInput x) {
        long customer=a.customer();
        if(!Set.of("SAFETY","MISLEADING_INFO","SERVICE_QUALITY","FRAUD","OTHER").contains(x.category())) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid report category.");
        if(a.exists("select 1 from shop_reports where reporter=? and created_at>clock_timestamp()-interval '24 hours' offset 4 limit 1",customer)) throw new com.gullygroom.common.exception.RateLimitExceededException(86400,"Shop report limit reached.");
        if(!a.exists("select 1 from shops where id=? and status='ACTIVE'",shop)) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND,"Shop unavailable.");
        UUID id=UUID.randomUUID(); a.db.update("insert into shop_reports(id,reporter,shop,category,description) values(?,?,?,?,?)",id,customer,shop,x.category(),x.description().strip());
        a.db.update("insert into shop_case_events(case_kind,case_id,actor,action,status) values('REPORT',?,?,'SUBMITTED','OPEN')",id,customer);
        return Map.of("id",id,"status","OPEN");
    }
    @PostMapping("/owner/shops/{shop}/appeals") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> appeal(@PathVariable long shop,@Valid @RequestBody AppealInput x) {
        long owner=a.owner(shop); UUID id=UUID.randomUUID();
        a.db.update("insert into shop_appeals(id,shop,owner,subject,explanation) values(?,?,?,?,?)",id,shop,owner,x.subject().strip(),x.explanation().strip());
        a.db.update("insert into shop_case_events(case_kind,case_id,actor,action,status) values('APPEAL',?,?,'SUBMITTED','OPEN')",id,owner);
        return Map.of("id",id,"status","OPEN");
    }
    @GetMapping("/owner/shops/{shop}/settlements")
    Map<String,Object> ownerSettlements(@PathVariable long shop,@RequestParam(defaultValue="0") long beforeId,@RequestParam(defaultValue="20") int limit) {
        a.owner(shop); if(beforeId<0 || limit<1 || limit>100) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid settlement page.");
        var rows=a.db.queryForList("select s.visit,s.amount_paise,s.status,s.failure_code,s.created,s.updated from settlement_items s join gg_visits v on v.id=s.visit where v.shop=? and (?=0 or s.created<?) order by s.created desc,s.visit desc limit ?",shop,beforeId,beforeId,limit+1);
        boolean more=rows.size()>limit; if(more) rows.removeLast(); return Map.of("rows",rows,"more",more);
    }
    @GetMapping("/owner/shops/{shop}/customers")
    Map<String,Object> customerCrm(@PathVariable long shop,@RequestParam(defaultValue="0") long beforeId,@RequestParam(defaultValue="20") int limit,@RequestParam(required=false) String search) {
        a.owner(shop); if(beforeId<0||limit<1||limit>100) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid customer page.");
        String term=search==null?"":search.strip(); if(term.length()>100) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Search is too long.");
        var rows=a.db.queryForList("""
          select u.id,p.full_name,u.mobile_e164,max(v.finishes) last_visit,count(v.id) visits,
            coalesce(sum(v.price) filter(where v.state='DONE'),0) completed_spend
          from gg_visits v join users u on u.id=v.customer left join user_profiles p on p.user_id=u.id
          where v.shop=? and (?=0 or u.id<?) and (?='' or lower(coalesce(p.full_name,'')||' '||coalesce(u.mobile_e164,'')) like lower('%'||?||'%'))
          group by u.id,p.full_name,u.mobile_e164 order by u.id desc limit ?
          """,shop,beforeId,beforeId,term,term,limit+1);
        boolean more=rows.size()>limit; if(more) rows.removeLast(); return Map.of("rows",rows,"more",more);
    }

    record ReviewDecision(@NotNull String status) {}
    @GetMapping("/admin/shop-reports") @PreAuthorize("hasRole('ADMIN')")
    List<Map<String,Object>> reports(@RequestParam(defaultValue="OPEN") String status,@RequestParam(defaultValue="100") int limit) {
        if(!Set.of("OPEN","IN_REVIEW","RESOLVED","DISMISSED").contains(status)||limit<1||limit>200) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid report filter.");
        return a.db.queryForList("select id,reporter,shop,category,description,status,created_at,updated_at from shop_reports where status=? order by created_at desc limit ?",status,limit);
    }
    @PutMapping("/admin/shop-reports/{id}/status") @PreAuthorize("hasRole('ADMIN')")
    Map<String,Object> reviewReport(@PathVariable UUID id,@Valid @RequestBody ReviewDecision x) {
        if(!Set.of("IN_REVIEW","RESOLVED","DISMISSED").contains(x.status())) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid report status.");
        SalonAccess.changed(a.db.update("update shop_reports set status=?,updated_at=clock_timestamp() where id=? and status in ('OPEN','IN_REVIEW')",x.status(),id));
        a.db.update("insert into shop_case_events(case_kind,case_id,actor,action,status) values('REPORT',?,?,'STATUS_CHANGED',?)",id,a.actor(),x.status());
        return a.one("select id,shop,category,status,updated_at from shop_reports where id=?",id);
    }
    @GetMapping("/admin/shop-appeals") @PreAuthorize("hasRole('ADMIN')")
    List<Map<String,Object>> appeals(@RequestParam(defaultValue="OPEN") String status,@RequestParam(defaultValue="100") int limit) {
        if(!Set.of("OPEN","IN_REVIEW","ACCEPTED","REJECTED").contains(status)||limit<1||limit>200) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid appeal filter.");
        return a.db.queryForList("select id,shop,owner,subject,explanation,status,created_at,updated_at from shop_appeals where status=? order by created_at desc limit ?",status,limit);
    }
    @PutMapping("/admin/shop-appeals/{id}/status") @PreAuthorize("hasRole('ADMIN')")
    Map<String,Object> reviewAppeal(@PathVariable UUID id,@Valid @RequestBody ReviewDecision x) {
        if(!Set.of("IN_REVIEW","ACCEPTED","REJECTED").contains(x.status())) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid appeal status.");
        SalonAccess.changed(a.db.update("update shop_appeals set status=?,updated_at=clock_timestamp() where id=? and status in ('OPEN','IN_REVIEW')",x.status(),id));
        a.db.update("insert into shop_case_events(case_kind,case_id,actor,action,status) values('APPEAL',?,?,'STATUS_CHANGED',?)",id,a.actor(),x.status());
        return a.one("select id,shop,subject,status,updated_at from shop_appeals where id=?",id);
    }
    @GetMapping("/shops/nearby")
    List<Map<String,Object>> nearby(@RequestParam @DecimalMin("-90") @DecimalMax("90") double latitude,
      @RequestParam @DecimalMin("-180") @DecimalMax("180") double longitude,
      @RequestParam(defaultValue="10") @DecimalMin("1") @DecimalMax("50") double radiusKm) {
        return a.db.queryForList("""
          select s.id,s.slug,s.name,s.description,s.shop_type,a.locality,a.city,a.latitude,a.longitude,
            (6371*2*asin(sqrt(power(sin(radians(a.latitude-?)/2),2)+cos(radians(?))*cos(radians(a.latitude))*power(sin(radians(a.longitude-?)/2),2)))) distance_km
          from shops s join shop_addresses a on a.shop_id=s.id where s.status='ACTIVE' and a.latitude is not null and a.longitude is not null
          and (6371*2*asin(sqrt(power(sin(radians(a.latitude-?)/2),2)+cos(radians(?))*cos(radians(a.latitude))*power(sin(radians(a.longitude-?)/2),2))))<=?
          order by distance_km,s.id limit 100
          """,latitude,latitude,longitude,latitude,latitude,longitude,radiusKm);
    }
    private static String blank(String value){return value==null||value.isBlank()?null:value.strip();}
}
