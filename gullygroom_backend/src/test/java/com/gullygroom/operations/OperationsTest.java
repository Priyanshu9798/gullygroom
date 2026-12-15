package com.gullygroom.operations;

import com.gullygroom.GullyGroomApplication;
import com.gullygroom.common.exception.*;
import com.gullygroom.notification.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(classes=GullyGroomApplication.class)
@AutoConfigureMockMvc
class OperationsTest {
    @Container @ServiceConnection static PostgreSQLContainer postgres=new PostgreSQLContainer("postgres:17.12-alpine");
    @Autowired JdbcTemplate db;
    @Autowired TeamService team;
    @Autowired InvitationService invites;
    @Autowired MockMvc mvc;
    @MockitoBean EmailSender mail;
    long owner,customer,shop,staff;
    String address,code,slug;

    long user(String email,String role){
        return db.queryForObject("insert into users(email,password_hash,role,account_status,email_verified) values(?,'disabled',?,'ACTIVE',true) returning id",Long.class,email,role);
    }
    void login(long id){
        var jwt=Jwt.withTokenValue("fixture").subject(""+id).header("alg","RS256").build();
        SecurityContextHolder.setContext(SecurityContextHolder.createEmptyContext());
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,List.of()));
    }
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    TeamService.Profile profile(){return new TeamService.Profile("Owner","Stylist","",3,"SENIOR","",true,true,null);}
    @BeforeEach void setup(){
        slug=UUID.randomUUID().toString();
        owner=user(slug+"@example.org","OWNER");
        address=slug+"-team@example.org";
        customer=user(address,"CUSTOMER");
        login(owner);
        shop=db.queryForObject("insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Studio',?,'GENTS','ACTIVE') returning id",Long.class,owner,slug);
        staff=(Long)team.save(shop,null,profile()).get("id");
        when(mail.send(any())).thenAnswer(call->{
            String text=call.<EmailMessage>getArgument(0).textBody();
            code=text.substring(text.lastIndexOf(' ')+1);
            return new DeliveryResult(true,"test","test");
        });
    }
    @Test void ownerMayWorkWithoutRoleChange(){
        assertThat(team.mine()).hasSize(1);
        assertThatThrownBy(()->team.save(shop,null,profile())).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        login(user(slug+"other@example.org","OWNER"));
        assertThatThrownBy(()->team.status(shop,staff,new TeamService.Status("INACTIVE",0L))).isInstanceOf(AccessDeniedException.class);
    }
    @Test void anonymousManagementDenied() throws Exception {
        clear();
        org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        mvc.perform(get("/api/v1/owner/shops/"+shop+"/staff")).andExpect(status().isUnauthorized());
    }
    InvitationService.Answer answer(){return new InvitationService.Answer(code,"Stylist");}
    @Test void revokedAndExpiredCannotJoin(){
        invites.send(shop,address,null,null);
        UUID id=(UUID)invites.list(shop).getFirst().get("id");
        invites.revoke(shop,id,0);
        login(customer);
        assertThatThrownBy(()->invites.answer(answer(),true)).isInstanceOf(ResourceNotFoundException.class);
        login(owner);
        invites.send(shop,address,null,null);
        db.update("update staff_invitations set expires_at=now()-interval '1 day' where shop_id=?",shop);
        login(customer);
        assertThatThrownBy(()->invites.answer(answer(),true)).isInstanceOf(ResourceNotFoundException.class);
    }
    @Test void resendInvalidatesAndDeclineConsumes(){
        invites.send(shop,address,null,null);
        var old=answer();
        invites.send(shop,null,(UUID)invites.list(shop).getFirst().get("id"),0L);
        login(customer);
        assertThatThrownBy(()->invites.answer(old,true)).isInstanceOf(ResourceNotFoundException.class);
        invites.answer(answer(),false);
        assertThatThrownBy(()->invites.answer(answer(),true)).isInstanceOf(ResourceNotFoundException.class);
    }
    int race(long actor,Runnable task) throws Exception {
        CyclicBarrier barrier=new CyclicBarrier(2);
        Callable<Integer> op=()->{
            login(actor);
            try {barrier.await(5,TimeUnit.SECONDS); task.run(); return 1;}
            catch(GullyGroomException | org.springframework.dao.DataIntegrityViolationException rejected){return 0;}
            finally{clear();}
        };
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(op); var b=pool.submit(op);
            return a.get(15,TimeUnit.SECONDS)+b.get(15,TimeUnit.SECONDS);
        }
    }
    @Test void onlyOneAcceptance() throws Exception {
        invites.send(shop,address,null,null);
        assertThat(race(customer,()->invites.answer(answer(),true))).isEqualTo(1);
        login(customer);
        assertThat(team.mine()).hasSize(1);
        assertThatThrownBy(()->invites.answer(answer(),true)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(db.queryForObject("select role from users where id=?",String.class,customer)).isEqualTo("CUSTOMER");
    }

    @Autowired ChairService chairs;
    ChairService.Chair chair(int n){return new ChairService.Chair(n,"Chair "+n,"",staff,"ACTIVE",null);}
    @Test void capacityAndRaces() throws Exception {
        for(int i=1;i<=3;i++) chairs.save(shop,null,chair(i));
        assertThat(race(owner,()->chairs.save(shop,null,chair(4)))).isEqualTo(1);
        assertThat(chairs.chairs(shop)).hasSize(4);
        assertThatThrownBy(()->chairs.save(shop,null,chair(5))).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(()->chairs.save(shop,null,chair(1))).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(race(owner,()->team.status(shop,staff,new TeamService.Status("INACTIVE",0L)))).isEqualTo(1);
        assertThat(chairs.chairs(shop)).allMatch(c->c.get("preferred_staff_id")==null);
    }

    @Autowired CatalogService catalog;
    CatalogService.Item item(BigDecimal price,int duration){
        return new CatalogService.Item("Cut","Description","HAIR",price,duration,5,true,0,"ACTIVE",null);
    }
    long service(){return (Long)catalog.save(shop,null,item(BigDecimal.TEN,30)).get("id");}
    @Test void invalidPricesDurationsAndDuplicateNames(){
        assertThatThrownBy(()->catalog.save(shop,null,item(BigDecimal.TEN.negate(),30))).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(()->catalog.save(shop,null,item(BigDecimal.TEN,241))).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        service();
        assertThatThrownBy(this::service).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    @Test void pricingAndCleanup(){
        var base=ServiceTerms.resolve(BigDecimal.TEN,30,5,null,null);
        assertThat(base.price()).isEqualByComparingTo("10");
        assertThat(base.duration()).isEqualTo(30);
        var custom=ServiceTerms.resolve(BigDecimal.TEN,30,5,new BigDecimal("123.45"),45);
        assertThat(custom.price()).isEqualByComparingTo("123.45");
        assertThat(custom.completion(Instant.EPOCH)).isEqualTo(Instant.EPOCH.plusSeconds(2700));
        assertThat(custom.release(Instant.EPOCH)).isEqualTo(Instant.EPOCH.plusSeconds(3000));
    }

    @Autowired AssignmentService assignments;
    @Test void scopedOverrides(){
        long service=service();
        var link=new AssignmentService.Link(null,45,true,null);
        assignments.assign(shop,staff,service,link);
        assertThat(assignments.mine(shop,staff).getFirst().terms().duration()).isEqualTo(45);
        long another=db.queryForObject("insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Second',?,'GENTS','ACTIVE') returning id",Long.class,owner,slug+"-b");
        long foreign=(Long)catalog.save(another,null,item(BigDecimal.ONE,30)).get("id");
        assertThatThrownBy(()->assignments.assign(shop,staff,foreign,link)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(()->db.update("insert into staff_services(shop_id,staff_id,service_id,active) values(?,?,?,true)",shop,staff,foreign))
            .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        catalog.archive(shop,service,0);
        assertThat(assignments.mine(shop,staff)).isEmpty();
    }


    @Autowired ScheduleService calendar;
    @Autowired LeaveService leave;
    @Autowired OperationalAvailabilityService availability;
    long sid,cid;
    final LocalDate monday=LocalDate.of(2038,1,4);
    Instant at(String time){return monday.atTime(LocalTime.parse(time)).atZone(ZoneId.of("Asia/Kolkata")).toInstant();}
    ScheduleService.Window w(String kind,int from,int to){
        return new ScheduleService.Window(1,null,kind,"",LocalTime.of(from,0),LocalTime.of(to,0));
    }
    void prepare(){
        sid=service();
        cid=(Long)chairs.save(shop,null,chair(1)).get("id");
        assignments.assign(shop,staff,sid,new AssignmentService.Link(null,null,true,null));
        long hours=db.queryForObject("insert into shop_business_hours(shop_id,day_of_week) values(?,1) returning id",Long.class,shop);
        db.update("insert into shop_business_intervals(business_hour_id,start_time,end_time) values(?,'09:00','20:00')",hours);
        calendar.replace(shop,staff,new ScheduleService.Week(0L,List.of(w("SHIFT",9,18),w("BREAK",13,14))));
    }
    List<String> check(String time){
        return availability.ownerCheck(shop,new OperationalAvailabilityService.Proposal(staff,cid,sid,at(time))).reasons();
    }
    @Test void intervals(){
        assertThatThrownBy(()->ScheduleService.validate(List.of(w("SHIFT",9,12),w("SHIFT",11,15)))).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(()->ScheduleService.validate(List.of(w("SHIFT",9,12),w("BREAK",12,13)))).isInstanceOf(BusinessRuleException.class);
        prepare();
        assertThat(check("12:25")).isEmpty();
        assertThat(check("12:26")).contains("STAFF_ON_BREAK");
        assertThat(check("14:00")).isEmpty();
        assertThat(check("08:00")).contains("SHOP_CLOSED");
        assertThat(check("17:30")).contains("OUTSIDE_WORKING_HOURS");
        chairs.block(shop,cid,new ChairService.Period(at("11:00"),at("12:00"),"repair"));
        assertThat(check("10:30")).contains("CHAIR_UNDER_MAINTENANCE");
        assertThat(check("12:00")).isEmpty();
        calendar.replace(shop,staff,new ScheduleService.Week(1L,List.of(w("SHIFT",9,18),
                new ScheduleService.Window(1,monday,"OFF","",LocalTime.MIN,LocalTime.NOON))));
        assertThat(check("12:00")).contains("OUTSIDE_WORKING_HOURS");
        team.status(shop,staff,new TeamService.Status("ARCHIVED",2L));
        assertThat(check("12:00")).contains("STAFF_INACTIVE");
    }
    @Test void partialLeave(){
        prepare();
        db.update("update shop_staff set user_id=? where id=?",customer,staff);
        login(customer);
        var p=new LeaveService.Request(at("10:00"),at("11:00"),"Personal");
        leave.create(shop,staff,p,false);
        long id=(Long)leave.list(shop,staff).getFirst().get("id");
        login(owner);
        assertThat(check("10:00")).isEmpty();
        leave.review(shop,id,new LeaveService.Review(0L,"APPROVED","OK"));
        assertThat(check("10:00")).contains("STAFF_ON_LEAVE");
        assertThat(check("11:00")).isEmpty();
        assertThatThrownBy(()->leave.create(shop,staff,p,true)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        login(customer);
        assertThatThrownBy(()->leave.cancel(shop,staff,id,0)).isInstanceOf(ConflictException.class);
    }
    @Test void publicProjection() throws Exception {
        prepare();
        clear();
        mvc.perform(get("/api/v1/shops/"+slug+"/staff")).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].display_name").value("Owner"))
            .andExpect(jsonPath("$[0].user_id").doesNotExist()).andExpect(jsonPath("$[0].email").doesNotExist());
        login(owner);
        catalog.archive(shop,sid,0);
        clear();
        mvc.perform(get("/api/v1/shops/"+slug+"/services")).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }
}
