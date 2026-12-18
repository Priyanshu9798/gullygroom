package com.gullygroom.operations;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import java.math.BigDecimal;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@RestController
@RequestMapping("/api/v1/visits")
@Transactional
class Visits {
    private final SalonAccess a;
    private final OperationalAvailabilityService availability;
    private final Clock clock;
    @Value("${GG_RZP_ID:}") private String key;
    @Value("${GG_RZP_SECRET:}") private String secret;

    Visits(SalonAccess a, OperationalAvailabilityService availability, Clock clock) {
        this.a=a;
        this.availability=availability;
        this.clock=clock;
    }

    private long customer() {
        long id=a.actor();
        if(!a.exists("select 1 from users where id=? and role='CUSTOMER' and account_status='ACTIVE'",id))
            throw new AccessDeniedException("Customer account required");
        return id;
    }

    private void require(boolean ok) {
        if(!ok) throw new ResponseStatusException(HttpStatus.CONFLICT,"Refresh and check this slot again");
    }

    private void expire() {
        a.db.update("update gg_visits set state='EXPIRED' where state in ('REQUESTED','PAY') and deadline<=clock_timestamp()");
    }

    @GetMapping("/menu")
    public Object menu(@RequestParam String slug) {
        customer();
        return a.db.queryForList("""
            select s.id shop,s.name salon,s.instant_booking instant,t.id staff,t.display_name barber,
            x.id service,x.name treatment,c.id chair,c.number seat
            from shops s join staff_services f on f.shop_id=s.id and f.active
            join shop_staff t on t.id=f.staff_id and t.status='ACTIVE' and t.bookable
            join shop_services x on x.id=f.service_id and x.status='ACTIVE'
            join shop_chairs c on c.shop_id=s.id and c.status='ACTIVE'
            where s.slug=? and s.status='ACTIVE' order by x.name,t.display_name,c.number
            """,slug);
    }

    record Pick(long shop,long staff,long service,long chair,Instant start) {}
    record Hold(UUID id,Pick pick,BigDecimal price,Instant release,boolean instant,String notes,int token) {}

    static int deposit(BigDecimal price) {
        int tenth=price.min(BigDecimal.valueOf(100)).movePointRight(1).intValue();
        return Math.max(100,tenth);
    }

    record Quote(Pick pick,BigDecimal price,int token,Instant completion,Instant release,String barber,int seat) {}

    @PostMapping("/quote")
    public Quote quote(@RequestBody Pick p) {
        long user=customer();
        var now=clock.instant();
        require(p.start()!=null && p.start().isAfter(now.plusSeconds(1200))
            && !p.start().isAfter(now.plusSeconds(7*86400L)));
        var candidates=a.db.queryForList("""
            select t.id staff,t.display_name,c.id chair,c.number seat
            from shop_staff t join staff_services ss on ss.staff_id=t.id and ss.active
            join shop_chairs c on c.shop_id=t.shop_id and c.status='ACTIVE'
            where t.shop_id=? and t.status='ACTIVE' and t.bookable and ss.service_id=?
            and (?=0 or t.id=?) and (?=0 or c.id=?)
            order by t.id,c.number
            """,p.shop(),p.service(),p.staff(),p.staff(),p.chair(),p.chair());
        for(var candidate:candidates) {
            long staff=(Long)candidate.get("staff"),chair=(Long)candidate.get("chair");
            var r=availability.evaluate(p.shop(),new OperationalAvailabilityService.Proposal(
                staff,chair,p.service(),p.start()));
            if(!r.eligible() || r.terms().price().compareTo(BigDecimal.ONE)<0) continue;
            if(a.exists("""
                select 1 from gg_visits where (state in ('CONFIRMED','DONE') or
                (state in ('REQUESTED','PAY') and deadline>clock_timestamp()))
                and ((starts<? and released>? and (staff=? or chair=?))
                or (starts<? and finishes>? and customer=?))
                """,Timestamp.from(r.release()),Timestamp.from(p.start()),staff,chair,
                Timestamp.from(r.completion()),Timestamp.from(p.start()),user)) continue;
            var pick=new Pick(p.shop(),staff,p.service(),chair,p.start());
            return new Quote(pick,r.terms().price(),deposit(r.terms().price()),r.completion(),
                r.release(),(String)candidate.get("display_name"),(Integer)candidate.get("seat"));
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT,"No slot available");
    }

    @PostMapping
    public Object hold(@RequestBody Hold h) {
        long user=customer();
        Pick p=h.pick();
        require(p!=null && h.id()!=null && h.price()!=null && h.notes()!=null && h.notes().length()<=300);
        a.db.queryForMap("select id from users where id=? for update",user);
        if(a.exists("select 1 from gg_visits where id=? and customer=?",h.id(),user))
            return Map.of("id",h.id());
        boolean instant=Boolean.TRUE.equals(a.db.queryForObject(
            "select instant_booking from shops where id=? for update",Boolean.class,p.shop()));
        expire();
        require(!a.exists("select 1 from gg_visits where customer=? and state in ('PAY','REQUESTED')",user));
        require(a.db.queryForObject("select count(*) from gg_visits where customer=? and state='CONFIRMED' and finishes>clock_timestamp()",Long.class,user)<3);
        var r=quote(p);
        require(r.pick().equals(p) && h.token()==r.token() && r.price().compareTo(h.price())==0
            && r.release().equals(h.release()) && h.instant()==instant);
        a.db.update("""
            insert into gg_visits(id,customer,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,deadline)
            values(?,?,?,?,?,?,?,?,?,?,?,?,?,clock_timestamp()+? * interval '1 minute')
            """,h.id(),user,p.shop(),p.staff(),p.chair(),p.service(),Timestamp.from(p.start()),
            Timestamp.from(r.completion()),Timestamp.from(r.release()),r.price(),r.token(),h.notes(),instant?"PAY":"REQUESTED",instant?5:10);
        return Map.of("id",h.id());
    }

    @GetMapping
    public Object list(@RequestParam(defaultValue="false") boolean owner) {
        long id=owner?a.actor():customer();
        String scope=owner?"s.owner_user_id=? and exists(select 1 from users where id=s.owner_user_id and role='OWNER' and account_status='ACTIVE')":"v.customer=?";
        var rows=a.db.queryForList("""
            select v.id,s.name salon,t.display_name barber,x.name treatment,c.number seat,v.price,v.token,v.notes,
            v.starts,v.finishes,v.deadline,v.payment is not null paid,v.gateway_order is not null ordered,
            case when v.state in ('PAY','REQUESTED') and v.deadline<=clock_timestamp() then 'EXPIRED' else v.state end state
            from gg_visits v join shops s on s.id=v.shop join shop_staff t on t.id=v.staff
            join shop_services x on x.id=v.service join shop_chairs c on c.id=v.chair where
            """+scope+" order by v.starts desc limit 100",id);
        for(var row:rows) for(String k:List.of("starts","finishes","deadline"))
            row.put(k,((Timestamp)row.get(k)).toInstant().toString());
        return Map.of("rows",rows,"shops",owner?a.db.queryForList(
            "select id,name,instant_booking instant from shops where owner_user_id=?",id):List.of());
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PostMapping("/policy/{shop}/{instant}")
    public void policy(@PathVariable long shop,@PathVariable boolean instant) {
        a.lock(shop);
        a.db.update("update shops set instant_booking=? where id=?",instant,shop);
    }

    @PostMapping("/{id}/{action}")
    public Object action(@PathVariable UUID id,@PathVariable String action) {
        var v=a.db.queryForMap("select * from gg_visits where id=? for update",id);
        boolean own=Set.of("approve","decline","finish","stop").contains(action);
        if(own) a.owner((Long)v.get("shop"));
        else require(Objects.equals(v.get("customer"),customer()));
        String state=(String)v.get("state");
        boolean pending=Set.of("REQUESTED","PAY").contains(state);
        boolean fresh=((Timestamp)v.get("deadline")).toInstant().isAfter(clock.instant());
        if(action.equals("order") || action.equals("sync")) return payment(id,v,state,fresh,action);
        String next=switch(action) {
            case "approve" -> { require(state.equals("REQUESTED") && fresh); yield "PAY"; }
            case "decline" -> { require(state.equals("REQUESTED") && fresh); yield "DECLINED"; }
            case "stop","cancel" -> {
                require((pending && fresh || state.equals("CONFIRMED")) &&
                    ((Timestamp)v.get("starts")).toInstant().isAfter(clock.instant()));
                yield "CANCELLED";
            }
            case "finish" -> {
                require(state.equals("CONFIRMED") && !((Timestamp)v.get("finishes")).toInstant().isAfter(clock.instant()));
                yield "DONE";
            }
            default -> throw new AccessDeniedException("Invalid action");
        };
        a.db.update("update gg_visits set state=?,deadline=clock_timestamp()+interval '5 minutes' where id=?",next,id);
        return Map.of("state",next);
    }

    private Object payment(UUID id,Map<String,Object> v,String state,boolean fresh,String action) {
        require(key.startsWith("rzp_test_") && !secret.isBlank());
        var factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        var client=RestClient.builder().requestFactory(factory).baseUrl("https://api.razorpay.com/v1")
            .defaultHeaders(headers->headers.setBasicAuth(key,secret)).build();
        int token=(Integer)v.get("token");
        String order=(String)v.get("gateway_order");
        if(action.equals("order")) {
            require(state.equals("PAY") && fresh);
            if(order==null) {
                var result=client.post().uri("/orders").body(Map.of("amount",token,"currency","INR","receipt",id.toString()))
                    .retrieve().body(Map.class);
                order=(String)result.get("id");
                require(order!=null && order.matches("order_[A-Za-z0-9]+"));
                a.db.update("update gg_visits set gateway_order=? where id=?",order,id);
            }
            return Map.of("key",key,"order_id",order,"amount",token,"currency","INR");
        }
        require(order!=null);
        if(v.get("payment")!=null) return Map.of("state",state);
        // Browser signals a refresh only. Retrieve evidence directly using our stored order.
        var result=client.get().uri("/orders/{order}/payments",order).retrieve().body(Map.class);
        for(Object item:(List<?>)result.get("items")) {
            if(item instanceof Map<?,?> pay && captured(pay,order,token)) {
                String pid=(String)pay.get("id");
                a.db.update("""
                    update gg_visits set payment=?,state=case when state='PAY' and deadline>clock_timestamp()
                    then 'CONFIRMED' when state='PAY' then 'EXPIRED' else state end where id=?
                    """,pid,id);
                return Map.of("received",true);
            }
        }
        return Map.of("received",false);
    }

    static boolean captured(Map<?,?> pay,String order,int token) {
        return order!=null && order.equals(pay.get("order_id"))
            && "captured".equals(pay.get("status")) && "INR".equals(pay.get("currency"))
            && Integer.toString(token).equals(String.valueOf(pay.get("amount")))
            && "0".equals(String.valueOf(pay.get("amount_refunded")))
            && pay.get("id") instanceof String pid && pid.matches("pay_[A-Za-z0-9]+");
    }
}
