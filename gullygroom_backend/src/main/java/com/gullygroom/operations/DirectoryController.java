package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
class DirectoryController {
    private final SalonAccess access;
    private final AssignmentService links;
    private final OperationalAvailabilityService availability;
    private final Clock clock;
    DirectoryController(SalonAccess access,AssignmentService links,OperationalAvailabilityService availability,Clock clock){
        this.access=access;this.links=links;this.availability=availability;this.clock=clock;
    }
    private long active(String slug){
        return (Long)access.one("select id from shops where slug=? and status='ACTIVE'",slug).get("id");
    }
    @GetMapping("/shops/{slug}/services")
    List<Map<String,Object>> services(@PathVariable String slug){
        return access.db.queryForList("""
            select id,name,category,description,price,duration,buffer,featured,image is not null as has_image
            from shop_services where shop_id=? and status='ACTIVE' order by featured desc,display_order,name
            """,active(slug));
    }
    @GetMapping(value="/shops/{slug}/services/{id}/image",produces="image/png")
    byte[] image(@PathVariable String slug,@PathVariable long id){
        return (byte[])access.one("select image from shop_services where shop_id=? and id=? and status='ACTIVE' and image is not null",
                active(slug),id).get("image");
    }
    @GetMapping("/shops/{slug}/staff")
    List<Map<String,Object>> staff(@PathVariable String slug){
        long shop=active(slug);
        var offers=links.offers(shop,null,null).stream().collect(java.util.stream.Collectors.groupingBy(AssignmentService.Offer::staffId));
        var people=access.db.queryForList("""
            select id,display_name,title,experience,level,specialization from shop_staff
            where shop_id=? and status='ACTIVE' and bookable order by display_name
            """,shop);
        people.removeIf(p->!offers.containsKey(p.get("id")));
        people.forEach(p->p.put("services",offers.get(p.get("id"))));
        return people;
    }
    @GetMapping("/shops/{slug}/staff/{id}/services")
    List<AssignmentService.Offer> byStaff(@PathVariable String slug,@PathVariable long id){
        return links.offers(active(slug),id,null);
    }
    @GetMapping("/shops/{slug}/chairs")
    List<Map<String,Object>> chairs(@PathVariable String slug){
        var now=java.sql.Timestamp.from(clock.instant());
        return access.db.queryForList("""
            select number,name from shop_chairs c where shop_id=? and status='ACTIVE'
            and not exists(select 1 from chair_unavailability u where u.chair_id=c.id and cancelled_at is null
            and starts<=? and ends>?) order by number
            """,active(slug),now,now);
    }
    @PostMapping("/owner/shops/{shop}/eligibility")
    OperationalAvailabilityService.Result check(@PathVariable long shop,@RequestBody @Valid OperationalAvailabilityService.Proposal p){
        return availability.ownerCheck(shop,p);
    }
}
