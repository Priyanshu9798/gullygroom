package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gullygroom.GullyGroomApplication;
import com.gullygroom.auth.RefreshSessionService;
import com.gullygroom.user.UserAccountRepository;
import com.zaxxer.hikari.HikariDataSource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.DeserializationFeature;
import java.util.Arrays;
import java.util.Locale;
import java.util.List;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpServletRequest;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(classes = GullyGroomApplication.class)
@AutoConfigureMockMvc
class Phase09aPerformanceTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.12-alpine")
        .withCommand("postgres", "-c", "log_min_duration_statement=0");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7.4.12-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry properties) {
        properties.add("spring.data.redis.host", redis::getHost);
        properties.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        properties.add("spring.data.redis.password", () -> "");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired HikariDataSource hikari;
    @Autowired ObjectMapper json;
    @Autowired RefreshSessionService sessions;
    @Autowired UserAccountRepository users;
    private int nextIp = 20;
    private String requestIp;
    private Long firstCustomer;
    private String bearer;

    @Test
    void representativePublicReadAndSearchPlans() throws Exception {
        seed(100);
        measure("small", 100);
        verifyRatedPage(70);
        seed(900);
        measure("medium", 1000);
        verifyRatedPage(700);
        var session = sessions.createInitialSession(users.findById(firstCustomer).orElseThrow(),
            new MockHttpServletRequest());
        bearer = "Bearer " + session.accessToken();
        sample("medium", "authenticated-me", "/api/v1/users/me");
        sample("medium", "booking-options", "/api/v1/visits/options?slug=phase09a-1");
        sample("medium", "customer-bookings", "/api/v1/visits?owner=false");
        bookingQuoteAndHold();
        concurrent("medium-list", "/api/v1/shops?size=20");
        db.update("update refresh_sessions set revoked_at=now(),revocation_reason='LOGOUT_ALL' where id=?",
            session.session().getId());
        var revoked = mvc.perform(get("/api/v1/users/me")
                .header("Authorization", bearer)
                .with(req -> { req.setRemoteAddr("192.0.2.99"); return req; }))
            .andReturn().getResponse();
        assertThat(revoked.getStatus()).isEqualTo(401);
        System.out.println("PHASE09A_AUTH revokedSessionRejected=true");
        db.queryForList("""
            select tablename,indexname from pg_indexes where schemaname='public'
            and tablename in ('shops','shop_addresses','shop_services','gg_visits','visit_reviews',
                'review_receipts','refresh_sessions','visit_refunds','salon_offers','media_assets')
            order by tablename,indexname
            """).forEach(row -> System.out.printf("PHASE09A_INDEX table=%s name=%s%n",
                row.get("tablename"), row.get("indexname")));
        System.out.printf("PHASE09A_REDIS usedMemoryBytes=%d totalCommands=%d%n",
            redisInfo("memory", "used_memory"), redisCommands());
    }

    private void seed(int additionalShops) {
        long oldCount = db.queryForObject("select count(*) from shops", Long.class);
        db.update("""
            insert into users(email,password_hash,role,account_status,email_verified)
            select 'phase09a-owner-'||n||'@example.invalid','disabled','OWNER','ACTIVE',true
            from generate_series(?::int, ?::int) n
            """, oldCount + 1, oldCount + additionalShops);
        long customer = db.queryForObject("""
            insert into users(email,password_hash,role,account_status,email_verified)
            values(?,'disabled','CUSTOMER','ACTIVE',true) returning id
            """, Long.class, "phase09a-customer-" + oldCount + "@example.invalid");
        db.update("insert into user_profiles(user_id,full_name) values(?,'Synthetic Customer')", customer);
        if (firstCustomer == null) firstCustomer = customer;
        db.update("""
            insert into shops(public_id,owner_user_id,name,slug,shop_type,status)
            select md5('phase09a-shop-'||n)::uuid, u.id,
                case when n%10=0 then 'Common Studio '||n else 'Rare Salon '||n end,
                'phase09a-'||n, case when n%3=0 then 'UNISEX' else 'GENTS' end,
                case when n%10=9 then 'PAUSED' else 'ACTIVE' end
            from generate_series(?::int, ?::int) n
            join users u on u.email='phase09a-owner-'||n||'@example.invalid'
            """, oldCount + 1, oldCount + additionalShops);
        db.update("""
            insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code)
            select id,'Synthetic Road',case when id%2=0 then 'Central' else 'North' end,
                case when id%3=0 then 'Pune' when id%3=1 then 'Mumbai' else 'Delhi' end,
                'Synthetic','482001' from shops where id>? and id<=?
            """, oldCount, oldCount + additionalShops);
        db.update("""
            insert into shop_staff(shop_id,user_id,display_name,bookable)
            select id,owner_user_id,'Synthetic Owner',true from shops where id>? and id<=?
            """, oldCount, oldCount + additionalShops);
        db.update("""
            insert into shop_chairs(shop_id,number,name,status)
            select id,1,'Chair 1','ACTIVE' from shops where id>? and id<=?
            """, oldCount, oldCount + additionalShops);
        db.update("""
            insert into shop_services(shop_id,name,category,price,duration,buffer,status,display_order)
            select s.id,'Service '||n,case when n%2=0 then 'HAIR' else 'BEARD' end,
                100+n,30,0,'ACTIVE',n
            from shops s cross join generate_series(1,10) n where s.id>? and s.id<=?
            """, oldCount, oldCount + additionalShops);
        db.update("""
            insert into gg_visits(id,customer,shop,staff,chair,service,starts,finishes,released,
                price,token,notes,state,deadline,source,payment)
            select md5('phase09a-visit-'||s.id||'-'||n)::uuid,?,s.id,t.id,c.id,min(x.id),
                '2020-01-01 00:00:00+00'::timestamptz+(s.id*20+n)*interval '2 hours',
                '2020-01-01 00:00:00+00'::timestamptz+(s.id*20+n)*interval '2 hours'+interval '30 minutes',
                '2020-01-01 00:00:00+00'::timestamptz+(s.id*20+n)*interval '2 hours'+interval '30 minutes',
                100,0,'','DONE','2020-01-01 00:00:00+00'::timestamptz,'ONLINE','synthetic-'||s.id||'-'||n
            from shops s join shop_staff t on t.shop_id=s.id join shop_chairs c on c.shop_id=s.id
            join shop_services x on x.shop_id=s.id
            cross join lateral generate_series(1,case when s.id%10=0 then 0 when s.id%10=1 then 20 else 10 end) n
            where s.id>? and s.id<=? group by s.id,t.id,c.id,n
            """, customer, oldCount, oldCount + additionalShops);
        if (oldCount == 0) {
            long stylist = db.queryForObject("""
                insert into users(email,password_hash,role,account_status,email_verified)
                values('phase09a-stylist@example.invalid','disabled','STAFF','ACTIVE',true) returning id
                """, Long.class);
            db.update("insert into shop_staff(shop_id,user_id,display_name,bookable) values(1,?,'Synthetic Stylist',true)", stylist);
            db.update("""
                insert into shop_business_hours(shop_id,day_of_week)
                select 1,n from generate_series(1,7) n
                """);
            db.update("""
                insert into shop_business_intervals(business_hour_id,start_time,end_time)
                select id,'09:00','17:00' from shop_business_hours where shop_id=1
                """);
            db.update("""
                insert into staff_services(shop_id,staff_id,service_id,active)
                select 1,t.id,min(x.id),true from shop_staff t join shop_services x on x.shop_id=t.shop_id
                where t.shop_id=1 and t.user_id=(select owner_user_id from shops where id=1)
                group by t.id
                """);
            db.update("""
                insert into staff_windows(shop_id,staff_id,weekday,kind,starts,ends)
                select 1,t.id,n,'SHIFT','09:00','17:00'
                from shop_staff t cross join generate_series(1,7) n
                where t.shop_id=1 and t.user_id=(select owner_user_id from shops where id=1)
                """);
        }
        db.update("""
            insert into salon_offers(shop,code,name,kind,discount_bps,budget_paise,max_redemptions,
                starts_at,ends_at,status,created_by)
            select s.id,'ACTIVE','Synthetic offer','PERCENT',500,100000,100,
                now()-interval '1 day',now()+interval '30 days','ACTIVE',s.owner_user_id
            from shops s where s.id>? and s.id<=? and s.id%100=1
            """, oldCount, oldCount + additionalShops);
        db.update("""
            insert into salon_offers(shop,code,name,kind,discount_bps,budget_paise,max_redemptions,
                starts_at,ends_at,status,created_by)
            select s.id,'EXPIRED','Synthetic expired offer','PERCENT',500,100000,100,
                now()-interval '30 days',now()-interval '1 day','ACTIVE',s.owner_user_id
            from shops s where s.id>? and s.id<=? and s.id%100=1
            """, oldCount, oldCount + additionalShops);
        db.update("""
            insert into review_receipts(visit,shop,recipient,performer,completed,received,performed)
            select v.id,v.shop,v.customer,t.user_id,v.finishes,v.finishes,v.finishes
            from gg_visits v join shop_staff t on t.shop_id=v.shop and t.id=v.staff
            where v.shop>? and v.shop<=?
            """, oldCount, oldCount + additionalShops);
        db.update("""
            insert into visit_reviews(visit,subject,rating,body,published)
            select r.visit,subject,1+(r.shop%5)::int,'Synthetic review',r.completed
            from review_receipts r cross join (values('SALON'),('BARBER')) subjects(subject)
            where r.shop>? and r.shop<=?
            """, oldCount, oldCount + additionalShops);
        db.execute("analyze");
        long shops = db.queryForObject("select count(*) from shops", Long.class);
        long services = db.queryForObject("select count(*) from shop_services", Long.class);
        long reviews = db.queryForObject("select count(*) from visit_reviews", Long.class);
        long visits = db.queryForObject("select count(*) from gg_visits", Long.class);
        long noReviews = db.queryForObject("""
            select count(*) from shops s where not exists (select from review_receipts r where r.shop=s.id)
            """, Long.class);
        long offers = db.queryForObject("select count(*) from salon_offers", Long.class);
        System.out.printf(Locale.ROOT, "PHASE09A_DATA shops=%d services=%d reviews=%d visits=%d%n",
            shops, services, reviews, visits);
        System.out.printf(Locale.ROOT, "PHASE09A_DISTRIBUTION noReviewShops=%d offers=%d cities=3%n", noReviews, offers);
        assertThat(shops).isEqualTo(oldCount + additionalShops);
        assertThat(services).isEqualTo(shops * 10);
        assertThat(reviews).isEqualTo(shops * 20);
        assertThat(visits).isEqualTo(shops * 10);
    }

    private void measure(String scale, int shops) throws Exception {
        sample(scale, "list", "/api/v1/shops?size=20");
        sample(scale, "common-search", "/api/v1/shops?q=Common&size=20");
        sample(scale, "rare-search", "/api/v1/shops?q=Rare%20Salon%20777&size=20");
        sample(scale, "combined-search", "/api/v1/shops?q=common&city=Mumbai&size=20&page=1");
        sample(scale, "city", "/api/v1/shops?city=Pune&size=20");
        sample(scale, "rated", "/api/v1/shops?minimumRating=2&size=20");
        sample(scale, "detail", "/api/v1/shops/phase09a-1");
        sample(scale, "reviews", "/api/v1/shops/phase09a-1/reviews");
        sample(scale, "services", "/api/v1/shops/phase09a-1/services");
        sample(scale, "offers", "/api/v1/shops/1/offers");
        sample(scale, "media", "/api/v1/shops/phase09a-1/media");
        sample(scale, "amenities", "/api/v1/amenities");
        explain(scale, "name", "select s.id from shops s join shop_addresses a on a.shop_id=s.id "
            + "where s.status='ACTIVE' and lower(s.name) like lower('%Common%') order by s.name,s.id limit 20");
        explain(scale, "city", "select s.id from shops s join shop_addresses a on a.shop_id=s.id "
            + "where s.status='ACTIVE' and lower(a.city)=lower('Pune') order by s.name,s.id limit 20");
        explain(scale, "rated-count", "select count(*) from shops s join shop_addresses a on a.shop_id=s.id "
            + "join salon_scores r on r.shop=s.id where s.status='ACTIVE' and r.mean>=2");
        System.out.printf(Locale.ROOT, "PHASE09A_POOL scale=%s active=%d idle=%d pending=%d total=%d%n",
            scale, hikari.getHikariPoolMXBean().getActiveConnections(),
            hikari.getHikariPoolMXBean().getIdleConnections(),
            hikari.getHikariPoolMXBean().getThreadsAwaitingConnection(),
            hikari.getHikariPoolMXBean().getTotalConnections());
    }

    private void verifyRatedPage(long expectedTotal) throws Exception {
        requestIp = "192.0.2." + nextIp++;
        var first = json.readTree(mvc.perform(get("/api/v1/shops?minimumRating=2&size=20")
            .with(req -> { req.setRemoteAddr(requestIp); return req; }))
            .andReturn().getResponse().getContentAsString());
        var beyond = json.readTree(mvc.perform(get("/api/v1/shops?minimumRating=2&size=20&page=100")
            .with(req -> { req.setRemoteAddr(requestIp); return req; }))
            .andReturn().getResponse().getContentAsString());
        var top = json.readTree(mvc.perform(get("/api/v1/shops?topRated=true&size=20")
            .with(req -> { req.setRemoteAddr(requestIp); return req; }))
            .andReturn().getResponse().getContentAsString());
        var none = json.readTree(mvc.perform(get("/api/v1/shops?minimumRating=5&city=NoSuchCity")
            .with(req -> { req.setRemoteAddr(requestIp); return req; }))
            .andReturn().getResponse().getContentAsString());
        assertThat(first.get("totalElements").asLong()).isEqualTo(expectedTotal);
        assertThat(first.get("items").size()).isEqualTo(20);
        assertThat(beyond.get("totalElements").asLong()).isEqualTo(expectedTotal);
        assertThat(beyond.get("items").size()).isZero();
        assertThat(top.get("totalElements").asLong()).isEqualTo(expectedTotal*8/7);
        assertThat(top.get("items").size()).isEqualTo(20);
        assertThat(none.get("totalElements").asLong()).isZero();
        assertThat(none.get("items").size()).isZero();
        System.out.printf("PHASE09A_RATED_CORRECTNESS total=%d topTotal=%d firstPage=20 beyondEnd=0 noMatch=0%n",
            expectedTotal, expectedTotal*8/7);
    }

    private void sample(String scale, String route, String path) throws Exception {
        requestIp = "192.0.2." + nextIp++;
        for (int i=0; i<5; i++) request(path);
        long[] elapsed = new long[30];
        int sqlBefore = statements(postgres.getLogs());
        long redisBefore = redisCommands();
        long heapBefore = Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();
        int bytes = 0;
        for (int i=0; i<30; i++) {
            long start = System.nanoTime();
            bytes = request(path);
            elapsed[i] = TimeUnit.NANOSECONDS.toMicros(System.nanoTime()-start);
        }
        int sqlAfter = statements(postgres.getLogs());
        long redisAfter = redisCommands();
        long heapAfter = Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();
        Arrays.sort(elapsed);
        System.out.printf(Locale.ROOT,
            "PHASE09A_API scale=%s route=%s n=30 p50Us=%d p95Us=%d responseBytes=%d sqlLogged=%d sqlPerRequest=%.2f redisCommands=%d heapBefore=%d heapAfter=%d%n",
            scale, route, elapsed[14], elapsed[28], bytes, sqlAfter-sqlBefore,
            (sqlAfter-sqlBefore)/30.0, redisAfter-redisBefore-1, heapBefore, heapAfter);
    }

    private void bookingQuoteAndHold() throws Exception {
        var roundTripJson = json.rebuild()
            .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build();
        String originalBearer = bearer;
        long newCustomer = db.queryForObject("""
            insert into users(email,password_hash,role,account_status,email_verified)
            values('phase09a-booking-customer@example.invalid','disabled','CUSTOMER','ACTIVE',true) returning id
            """, Long.class);
        db.update("insert into user_profiles(user_id,full_name) values(?,'Synthetic Booking Customer')", newCustomer);
        bearer = "Bearer " + sessions.createInitialSession(users.findById(newCustomer).orElseThrow(),
            new MockHttpServletRequest()).accessToken();
        long service = db.queryForObject("select min(id) from shop_services where shop_id=1", Long.class);
        var start = LocalDate.now(ZoneId.of("Asia/Kolkata"))
            .with(TemporalAdjusters.next(DayOfWeek.MONDAY))
            .atTime(10, 0).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        var pick = new Allocation.Pick(1, 0, 0, List.of(service), Allocation.Mode.AUTO, start);
        String body = json.writeValueAsString(pick);
        requestIp = "192.0.2." + nextIp++;
        for (int i=0; i<5; i++) postJson("/api/v1/visits/quote", body);
        long[] elapsed = new long[24];
        int sqlBefore = statements(postgres.getLogs());
        String quote = null;
        for (int i=0; i<24; i++) {
            long begin = System.nanoTime();
            quote = postJson("/api/v1/visits/quote", body);
            elapsed[i] = TimeUnit.NANOSECONDS.toMicros(System.nanoTime()-begin);
        }
        int sqlAfter = statements(postgres.getLogs());
        Arrays.sort(elapsed);
        System.out.printf(Locale.ROOT,
            "PHASE09A_BOOKING operation=quote n=24 p50Us=%d p95Us=%d sqlPerRequest=%.2f responseBytes=%d%n",
            elapsed[11], elapsed[22], (sqlAfter-sqlBefore)/24.0, quote.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
        var q = roundTripJson.readValue(quote, Allocation.Quote.class);
        var repriced = roundTripJson.readValue(postJson("/api/v1/visits/quote", roundTripJson.writeValueAsString(q.pick())), Allocation.Quote.class);
        assertThat(repriced.pick()).isEqualTo(q.pick());
        assertThat(repriced.price()).isEqualByComparingTo(q.price());
        assertThat(repriced.release()).isEqualTo(q.release());
        assertThat(repriced.token()).isEqualTo(q.token());
        assertThat(db.queryForObject("select instant_booking from shops where id=1", Boolean.class)).isFalse();
        assertThat(db.queryForObject("select count(*) from gg_visits where customer=? and state in ('PAY','REQUESTED')", Long.class, newCustomer)).isZero();
        assertThat(db.queryForObject("""
            select count(*) from visit_history h join gg_visits v on v.id=h.visit
            where v.customer=? and h.prior is null and h.recorded>now()-interval '1 hour'
            """, Long.class, newCustomer)).isZero();
        var hold = new Visits.Hold(UUID.randomUUID(), q.pick(), q.price(), q.release(), false,
            "synthetic performance hold", q.token(), q.additional());
        int beforeHold = statements(postgres.getLogs());
        long begin = System.nanoTime();
        String first = postJson("/api/v1/visits", json.writeValueAsString(hold));
        long holdUs = TimeUnit.NANOSECONDS.toMicros(System.nanoTime()-begin);
        int holdSql = statements(postgres.getLogs()) - beforeHold;
        assertThat(json.readTree(first).get("id").asText()).isEqualTo(hold.id().toString());
        assertThat(db.queryForObject("select count(*) from gg_visits where id=?", Long.class, hold.id())).isOne();
        System.out.printf(Locale.ROOT, "PHASE09A_BOOKING operation=hold n=1 elapsedUs=%d sqlLogged=%d state=%s%n",
            holdUs, holdSql, db.queryForObject("select state from gg_visits where id=?", String.class, hold.id()));
        bearer = originalBearer;
    }

    private String postJson(String path, String body) throws Exception {
        var response = mvc.perform(post(path).contentType("application/json").content(body)
            .header("Authorization", bearer)
            .with(req -> { req.setRemoteAddr(requestIp); return req; }))
            .andReturn().getResponse();
        assertThat(response.getStatus()).describedAs(path + " " + response.getContentAsString()).isEqualTo(200);
        return response.getContentAsString();
    }

    private long redisCommands() throws Exception {
        return redisInfo("stats", "total_commands_processed");
    }

    private long redisInfo(String section, String key) throws Exception {
        var result=redis.execInContainer("redis-cli", "INFO", section);
        assertThat(result.getExitCode()).isZero();
        return result.getStdout().lines().filter(line -> line.startsWith(key+":"))
            .map(line -> line.substring(line.indexOf(':')+1).strip()).mapToLong(Long::parseLong).findFirst().orElseThrow();
    }

    private void concurrent(String label, String path) throws Exception {
        long start = System.nanoTime();
        try (var pool = Executors.newFixedThreadPool(4)) {
            var tasks = new java.util.ArrayList<java.util.concurrent.Callable<Long>>();
            for (int worker=0; worker<4; worker++) {
                int ip=120+worker;
                tasks.add(() -> {
                    long total=0;
                    for (int i=0;i<10;i++) {
                        long one=System.nanoTime();
                        var response=mvc.perform(get(path).with(req -> {
                            req.setRemoteAddr("192.0.2."+ip); return req;
                        })).andReturn().getResponse();
                        assertThat(response.getStatus()).isEqualTo(200);
                        total+=TimeUnit.NANOSECONDS.toMicros(System.nanoTime()-one);
                    }
                    return total;
                });
            }
            var results=pool.invokeAll(tasks);
            for(var result:results) result.get();
        }
        long wallMillis=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start);
        System.out.printf(Locale.ROOT,"PHASE09A_CONCURRENT route=%s requests=40 threads=4 wallMs=%d throughputPerSecond=%.1f pending=%d%n",
            label,wallMillis,40000.0/wallMillis,hikari.getHikariPoolMXBean().getThreadsAwaitingConnection());
    }

    private int request(String path) throws Exception {
        var request = get(path).with(req -> { req.setRemoteAddr(requestIp); return req; });
        if (bearer != null) request.header("Authorization", bearer);
        var response = mvc.perform(request)
            .andReturn().getResponse();
        assertThat(response.getStatus()).describedAs(path + " " + response.getContentAsString()).isEqualTo(200);
        return response.getContentAsByteArray().length;
    }

    private static int statements(String logs) {
        return (int) logs.lines().filter(line -> line.contains("duration:") &&
            (line.contains("execute ") || line.contains("statement:"))).count();
    }

    private void explain(String scale, String label, String query) {
        List<String> plan = db.queryForList("explain (analyze, buffers, format text) " + query, String.class);
        System.out.printf("PHASE09A_PLAN scale=%s query=%s plan=%s%n", scale, label, String.join(" | ", plan));
    }
}
