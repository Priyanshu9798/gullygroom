package com.gullygroom.operations;

import java.util.*;
import com.gullygroom.operations.Allocation.*;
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
    private final Allocation availability;
    private final Clock clock;
    @Value("${GG_RZP_ID:}") private String key;
    @Value("${GG_RZP_SECRET:}") private String secret;

    Visits(SalonAccess a, Allocation availability, Clock clock) {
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


 @Value("${BOOKING_PAYMENT_MINUTES:10}") int payMinutes;
 @Value("${BOOKING_APPROVAL_MINUTES:10}") int approvalMinutes;
 record Hold(UUID id,Pick pick,BigDecimal price,Instant release,boolean instant,String notes,int token,boolean additional){}
 record Search(Pick pick,LocalDate date){}
 @PostMapping("/slots")
 public List<Quote> slots(@RequestBody Search search){return availability.find(search.pick,search.date,customer(),null,false);}
 @PostMapping("/quote")
 public Quote quote(@RequestBody Pick p){return availability.quote(p,customer(),null,false);}
 static String hash(Object value){
 try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(value.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
 catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
 }
 void snapshot(UUID id,Quote q){
 int index=0;
 for(var item:q.items()){
 var terms=item.terms();
 a.db.update("insert into visit_items values(?,?,?,?,?,?,?)",id,index++,item.serviceId(),item.name(),terms.price(),terms.duration(),terms.buffer());
 }
 }
    @PostMapping
    public Object hold(@RequestBody Hold h) {
        long user=customer();
        Pick p=h.pick();
        require(p!=null && h.id()!=null && h.price()!=null && h.notes()!=null && h.notes().length()<=300);
        a.db.queryForMap("select id from users where id=? for update",user);
        if(a.exists("select 1 from gg_visits where id=? and customer=? and fingerprint=?",h.id(),user,hash(h)))
            return Map.of("id",h.id());
        require(!a.exists("select 1 from gg_visits where id=?",h.id()));
        boolean instant=Boolean.TRUE.equals(a.db.queryForObject(
            "select instant_booking from shops where id=? for update",Boolean.class,p.shop()));
        expire();
        require(!a.exists("select 1 from gg_visits where customer=? and state in ('PAY','REQUESTED')",user));
        require(a.db.queryForObject("select count(*) from gg_visits where customer=? and state='CONFIRMED' and finishes>clock_timestamp()",Long.class,user)<3);
        var r=quote(p);
        require(r.additional()==h.additional() && r.pick().equals(p) && h.token()==r.token() && r.price().compareTo(h.price())==0
            && r.release().equals(h.release()) && h.instant()==instant);
        a.db.update("""
            insert into gg_visits(id,customer,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,actor,fingerprint,additional,deadline)
            values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,least(?::timestamptz,clock_timestamp()+? * interval '1 minute'))
            """,h.id(),user,p.shop(),p.staff(),p.chair(),p.services().getFirst(),Timestamp.from(p.start()),
            Timestamp.from(r.completion()),Timestamp.from(r.release()),r.price(),r.token(),h.notes(),instant?"PAY":"REQUESTED",user,hash(h),r.additional(),Timestamp.from(p.start()),instant?payMinutes:approvalMinutes);
        snapshot(h.id(),r);
        return Map.of("id",h.id());
    }

    @GetMapping
    public Object list(@RequestParam(defaultValue="false") boolean owner,@RequestParam(defaultValue="false") boolean staff) {
        long id=owner||staff?a.actor():customer();
        String scope=staff?"t.user_id=? and t.status='ACTIVE' and exists(select 1 from users where id=t.user_id and account_status='ACTIVE')":owner?"s.owner_user_id=? and exists(select 1 from users where id=s.owner_user_id and role='OWNER' and account_status='ACTIVE')":"v.customer=?";
        var rows=a.db.queryForList("""
            select v.id,v.reason,v.proposed,v.estimate,v.additional,s.slug,v.shop,v.staff,s.name salon,t.display_name barber,(select string_agg(i.name,', ' order by position) from visit_items i where i.visit=v.id) treatment,c.number seat,v.price,v.token,v.notes,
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

    record Decision(String reason,Instant time){}
    record Rules(int step,int notice,int days,int grace){}
    @PostMapping("/rules/{shop}")
    public void rules(@PathVariable long shop,@RequestBody Rules r){
      a.lock(shop);
      a.db.update("update shops set slot_minutes=?,notice_minutes=?,advance_days=?,grace_minutes=? where id=?",r.step,r.notice,r.days,r.grace,shop);
    }
    @PostMapping("/{id}/{action}")
    public Object action(@PathVariable UUID id,@PathVariable String action,@RequestBody(required=false) Decision body) {
 var v=a.one("select * from gg_visits where id=? for update",id);
 long shop=(long)v.get("shop");
 long actor=a.actor();
 boolean attendance=Set.of("checkin","start","finish","delay").contains(action);
 if(attendance && a.exists("select 1 from shop_staff t join users u on u.id=t.user_id where t.shop_id=? and t.id=? and u.id=? and u.account_status='ACTIVE' and t.status='ACTIVE'",shop,v.get("staff"),actor)){}
 else if(attendance||Set.of("approve","decline","stop","noshow","propose").contains(action)) a.owner(shop);
 else require(Objects.equals(v.get("customer"),customer()));
 String state=(String)v.get("state");
 boolean pending=Set.of("REQUESTED","PAY").contains(state);
 Instant now=clock.instant(),start=((Timestamp)v.get("starts")).toInstant();
 boolean fresh=((Timestamp)v.get("deadline")).toInstant().isAfter(now);
 String reason=body==null||body.reason==null?action:body.reason.strip();
 require(reason.length()<=300);
 if(action.equals("order")||action.equals("sync"))return payment(id,v,state,fresh,action);
 if(action.equals("propose")||action.equals("rejectProposal")){
 require(state.equals("CONFIRMED")||state.equals("REQUESTED")&&fresh);
 boolean propose=action.equals("propose");
 require(propose?body!=null&&body.time!=null&&body.time.isAfter(now):v.get("proposed")!=null);
 a.db.update("update gg_visits set proposed=?,actor=?,reason=? where id=?",propose?Timestamp.from(body.time):null,actor,reason,id);
 return Map.of("state",state);
 }
 String next=switch(action){
 case "approve" -> {require(state.equals("REQUESTED")&&fresh);yield "PAY";}
 case "decline" -> {require(state.equals("REQUESTED")&&fresh&&!reason.isBlank());yield "DECLINED";}
 case "stop","cancel" -> {require((pending&&fresh||state.equals("CONFIRMED"))&&start.isAfter(now));yield "CANCELLED";}
 case "checkin" -> {require(state.equals("CONFIRMED")&&!now.isBefore(start.minusSeconds(1800)));yield "CHECKED_IN";}
 case "start" -> {require(state.equals("CHECKED_IN")&&!now.isBefore(start));yield "IN_PROGRESS";}
 case "finish" -> {require(state.equals("IN_PROGRESS"));yield "DONE";}
 case "noshow" -> {require(state.equals("CONFIRMED")&&!now.isBefore(start.plusSeconds(60L*a.db.queryForObject("select grace_minutes from shops where id=?",Integer.class,shop))));yield "NO_SHOW";}
 default -> throw new AccessDeniedException("Invalid action");
 };
 a.db.update("update gg_visits set state=?,actor=?,reason=?,proposed=null,deadline=case when ?='PAY' then least(starts,clock_timestamp()+? * interval '1 minute') else deadline end where id=?",next,actor,reason,next,payMinutes,id);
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
