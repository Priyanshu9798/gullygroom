package com.gullygroom.operations;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.gullygroom.GullyGroomApplication;
import com.gullygroom.common.exception.*;
import com.gullygroom.notification.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(classes = GullyGroomApplication.class, properties = {
    "DOCUMENT_PURGE_POLL_MS=86400000", "DOCUMENT_UPLOAD_RECONCILE_MS=86400000",
    "STAFF_INVITATION_EMAIL_POLL_MS=86400000", "STAFF_INVITATION_EMAIL_CLEANUP_MS=86400000",
    "FINANCIAL_INCIDENT_POLL_MS=86400000"
})
@AutoConfigureMockMvc
class OperationsTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(Boolean.getBoolean("rc.pg18") ? "postgres:18.7-alpine" : "postgres:17.12-alpine");

    @Autowired
    JdbcTemplate db;

    @Autowired
    PlatformBookingSettings platformBookingSettings;

    @Autowired
    PlatformSettingsController platformSettingsController;

    @Autowired
    PricingAdminController pricingAdminController;

    @Autowired
    TeamService team;

    @Autowired
    InvitationService invites;

    @Autowired
    InvitationEmailOutbox invitationOutbox;

    @Autowired
    InvitationOtpEnvelope invitationEnvelope;

    @Autowired
    MockMvc mvc;

    @Autowired
    SettlementDigestWorker settlementDigestWorker;

    @MockitoBean
    EmailSender mail;

    long owner, customer, shop, staff;
    String address, slug;
    InvitationService.Answer lastInvitationAnswer;
    UUID lastInvitationJob;

    long user(String email, String role) {
        return db.queryForObject(
            "insert into users(email,password_hash,role,account_status,email_verified) values(?,'disabled',?,'ACTIVE',true) returning id",
            Long.class,
            email,
            role
        );
    }

    void login(long id) {
        var jwt = Jwt.withTokenValue("fixture")
            .subject("" + id)
            .header("alg", "RS256")
            .build();
        SecurityContextHolder.setContext(SecurityContextHolder.createEmptyContext());
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void platformBookingSettingsUseV60DefaultsAuditCasAndFreshMfa() {
        var before=platformBookingSettings.current();
        assertThat(before.paymentMinutes()).isEqualTo(10);
        assertThat(before.approvalMinutes()).isEqualTo(10);
        long admin=user(UUID.randomUUID()+"@example.org","ADMIN");
        var stale=Jwt.withTokenValue("fixture").subject(Long.toString(admin)).header("alg","RS256").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(stale,
            List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))));
        var update=new PlatformBookingSettings.Update(before.revision(),10,10,"Synthetic policy review");
        assertThatThrownBy(() -> platformSettingsController.update(stale,update))
            .isInstanceOf(AccessDeniedException.class);
        assertThat(platformBookingSettings.current().revision()).isEqualTo(before.revision());

        var fresh=Jwt.withTokenValue("fixture").subject(Long.toString(admin)).header("alg","RS256")
            .claim(com.gullygroom.security.JwtTokenService.CLAIM_MFA_VERIFIED,true)
            .claim(com.gullygroom.security.JwtTokenService.CLAIM_MFA_AUTH_TIME,System.currentTimeMillis())
            .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(fresh,
            List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))));
        var saved=platformSettingsController.update(fresh,update);
        assertThat(saved.revision()).isEqualTo(before.revision()+1);
        assertThat(platformBookingSettings.current().revision()).isEqualTo(saved.revision());
        assertThat(platformBookingSettings.history()).anySatisfy(row -> {
            assertThat(row.revision()).isEqualTo(saved.revision());
            assertThat(row.actor()).isEqualTo(admin);
            assertThat(row.reason()).isEqualTo("Synthetic policy review");
        });
        assertThatThrownBy(() -> platformBookingSettings.update(admin,update))
            .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }

    @Test
    void platformPricingRejectsStaleAdminRevisionWithoutMutation() {
        var before=pricingService.list().stream().filter(p -> p.shopId()==null).findFirst().orElseThrow();
        long admin=user(UUID.randomUUID()+"@example.org","ADMIN");
        var stale=new PricingAdminController.Update(before.revision()-1,before.model(),before.paymentMode(),
            before.customerFeePaise(),before.commissionMinimumPaise(),before.commissionRateBps(),
            before.combinedMinimumPaise(),before.customerAllocationBps(),before.minimumServicePaise(),
            "Synthetic stale revision");
        assertThatThrownBy(() -> pricingService.update(null,admin,stale))
            .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        var after=pricingService.list().stream().filter(p -> p.shopId()==null).findFirst().orElseThrow();
        assertThat(after).isEqualTo(before);
    }

    @Test
    void platformPricingWriteRequiresFreshAdministratorMfa() {
        var before=pricingService.list().stream().filter(p -> p.shopId()==null).findFirst().orElseThrow();
        long admin=user(UUID.randomUUID()+"@example.org","ADMIN");
        var input=new PricingAdminController.Update(before.revision(),before.model(),before.paymentMode(),
            before.customerFeePaise(),before.commissionMinimumPaise(),before.commissionRateBps(),
            before.combinedMinimumPaise(),before.customerAllocationBps(),before.minimumServicePaise(),
            "Synthetic MFA policy review");
        var stale=Jwt.withTokenValue("fixture").subject(Long.toString(admin)).header("alg","RS256").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(stale,
            List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))));
        assertThatThrownBy(() -> pricingAdminController.updateGlobal(stale,input))
            .isInstanceOf(AccessDeniedException.class);
        assertThat(pricingService.list().stream().filter(p -> p.shopId()==null).findFirst().orElseThrow())
            .isEqualTo(before);
        var fresh=Jwt.withTokenValue("fixture").subject(Long.toString(admin)).header("alg","RS256")
            .claim(com.gullygroom.security.JwtTokenService.CLAIM_MFA_VERIFIED,true)
            .claim(com.gullygroom.security.JwtTokenService.CLAIM_MFA_AUTH_TIME,System.currentTimeMillis())
            .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(fresh,
            List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))));
        assertThat(pricingAdminController.updateGlobal(fresh,input).revision()).isEqualTo(before.revision()+1);
    }

    TeamService.Profile profile() {
        return new TeamService.Profile("Owner", "Stylist", "", 3, "SENIOR", "", true, true, null);
    }

    @BeforeEach
    void setup() {
        createSalonFixture();
        lastInvitationAnswer=null;
        lastInvitationJob=null;
    }

    private void createSalonFixture() {
        slug = UUID.randomUUID().toString();
        owner = user(slug + "@example.org", "OWNER");
        address = slug + "-team@example.org";
        customer = user(address, "STAFF");
        login(owner);
        shop = db.queryForObject(
            "insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Studio',?,'GENTS','ACTIVE') returning id",
            Long.class,
            owner,
            slug
        );
        db.update("update shops set introduction_started_at=now()-interval '31 days' where id=?",shop);
        // Keep the long-standing payment fixture amount while exercising the
        // new configurable policy through a salon override.
        db.update("""
            insert into pricing_policies(shop_id,model,payment_mode,customer_fee_paise,
              commission_minimum_paise,commission_rate_bps,combined_minimum_paise,
              customer_allocation_bps,minimum_service_paise)
            values(?,'CUSTOMER_PLUS_COMMISSION','SPLIT',0,500,0,500,5000,0)
            """, shop);
        staff = (Long) team.save(shop, null, profile()).get("id");
    }

    @Test
    void ownerMayWorkWithoutRoleChange() {
        assertThat(team.mine()).hasSize(1);
        assertThatThrownBy(() -> team.save(shop, null, profile())).isInstanceOf(
            org.springframework.dao.DataIntegrityViolationException.class
        );
        login(user(slug + "other@example.org", "OWNER"));
        assertThatThrownBy(() ->
            team.status(shop, staff, new TeamService.Status("INACTIVE", 0L))
        ).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void anonymousManagementDenied() throws Exception {
        clear();
        org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        mvc.perform(get("/api/v1/owner/shops/" + shop + "/staff")).andExpect(status().isUnauthorized());
    }

    @Autowired
    SalonAccess salonAccess;

    @Test
    void independentSalonsRejectForeignOwnerStaffAndRevokedMembership() {
        long otherOwner = user(slug + "-owner-b@example.org", "OWNER");
        long otherShop = db.queryForObject(
            "insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Second',?,'GENTS','ACTIVE') returning id",
            Long.class, otherOwner, slug + "-independent"
        );
        login(otherOwner);
        long otherStaff = (Long) team.save(otherShop, null, profile()).get("id");
        long staffUser = user(slug + "-staff-b@example.org", "STAFF");
        long membership = db.queryForObject(
            "insert into shop_staff(shop_id,user_id,display_name,level,status) values(?,?,'Staff B','JUNIOR','ACTIVE') returning id",
            Long.class, otherShop, staffUser
        );

        login(owner);
        assertThatThrownBy(() -> team.detail(otherShop, otherStaff)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> team.status(otherShop, otherStaff, new TeamService.Status("INACTIVE", 0L)))
            .isInstanceOf(AccessDeniedException.class);
        assertThat(db.queryForObject("select status from shop_staff where id=?", String.class, otherStaff)).isEqualTo("ACTIVE");

        login(staffUser);
        salonAccess.member(otherShop, membership);
        assertThatThrownBy(() -> salonAccess.member(shop, membership)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> team.detail(otherShop, otherStaff)).isInstanceOf(AccessDeniedException.class);
        db.update("update shop_staff set status='INACTIVE' where id=?", membership);
        assertThatThrownBy(() -> salonAccess.member(otherShop, membership)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void formerStaffWithCustomerRoleCannotUseActiveStaffMembership() {
        long staffUser = user(slug + "-former-staff@example.org", "STAFF");
        long membership = db.queryForObject(
            "insert into shop_staff(shop_id,user_id,display_name,level,status) values(?,?,'Former Staff','JUNIOR','ACTIVE') returning id",
            Long.class, shop, staffUser
        );
        login(staffUser);
        salonAccess.member(shop, membership);
        db.update("update users set role='CUSTOMER' where id=?", staffUser);
        assertThatThrownBy(() -> salonAccess.member(shop, membership)).isInstanceOf(AccessDeniedException.class);
    }

    InvitationService.Answer answer() {
        var jobs=db.queryForList("""
            select j.id,j.invitation,j.otp_generation,j.event,j.nonce,j.ciphertext,j.key_version,i.email
            from staff_invitation_email_jobs j join staff_invitations i on i.id=j.invitation
            where i.email like ? and j.event in ('INVITE','RESEND')
              and j.ciphertext is not null order by j.created_at desc,j.id desc limit 1
            """,slug+"%");
        if (!jobs.isEmpty()) {
            var job=jobs.getFirst();
            UUID jobId=(UUID)job.get("id");
            if (!jobId.equals(lastInvitationJob)) {
                UUID id=(UUID)job.get("invitation");
                String otp=invitationEnvelope.open(jobId,id,((Number)job.get("otp_generation")).longValue(),
                    (String)job.get("event"),(String)job.get("email"),(byte[])job.get("nonce"),
                    (byte[])job.get("ciphertext"),((Number)job.get("key_version")).intValue());
                lastInvitationAnswer=new InvitationService.Answer(id,otp,"Stylist");
                lastInvitationJob=jobId;
            }
        }
        return lastInvitationAnswer;
    }

    @Test
    void revokedAndExpiredCannotJoin() {
        invites.send(shop, address, null, null);
        var revokedAnswer=answer();
        UUID id = (UUID) invites.list(shop).getFirst().get("id");
        invites.revoke(shop, id, 0);
        login(customer);
        assertThatThrownBy(() -> invites.answer(revokedAnswer, true)).isInstanceOf(
            ResourceNotFoundException.class
        );
        login(owner);
        invites.send(shop, address, null, null);
        db.update("""
            update staff_invitations set expires_at=now()-interval '1 day',
              otp_issued_at=now()-interval '2 days',
              otp_expires_at=now()-interval '1 day' - interval '1 minute' where shop_id=?
            """, shop);
        login(customer);
        assertThatThrownBy(() -> invites.answer(answer(), true)).isInstanceOf(
            ResourceNotFoundException.class
        );
    }

    @Test
    void resendInvalidatesAndDeclineConsumes() {
        invites.send(shop, address, null, null);
        var old = answer();
        db.update("update staff_invitations set otp_issued_at=now()-interval '61 seconds' where id=?",old.invitation());
        invites.send(shop, null, (UUID) invites.list(shop).getFirst().get("id"), 0L);
        login(customer);
        assertThatThrownBy(() -> invites.answer(old, true)).isInstanceOf(ResourceNotFoundException.class);
        var replacement=answer();
        invites.answer(replacement, false);
        assertThatThrownBy(() -> invites.answer(replacement, true)).isInstanceOf(
            ResourceNotFoundException.class
        );
    }

    @Test
    void customerCannotJoinStaff() {
        String other = slug + "-other@example.org";
        long id = user(other, "CUSTOMER");
        invites.send(shop, other, null, null);
        login(id);
        assertThatThrownBy(() -> invites.inbox()).isInstanceOf(
            org.springframework.security.access.AccessDeniedException.class);
        assertThatThrownBy(() -> invites.answer(answer(), true)).isInstanceOf(
            ResourceNotFoundException.class
        );
        assertThatThrownBy(() -> team.mine()).isInstanceOf(
            org.springframework.security.access.AccessDeniedException.class);
    }

    @Test
    void staffMembershipAndInvitationHttpRejectWrongRolesWithoutChangingInvitations() throws Exception {
        invites.send(shop, address, null, null);
        long outsider = user(slug + "-outsider@example.org", "CUSTOMER");
        Integer before = db.queryForObject("select count(*) from staff_invitations where shop_id=?", Integer.class, shop);

        mvc.perform(get("/api/v1/staff/memberships")
            .with(documentUser(outsider, "CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/staff/invitations")
            .with(documentUser(outsider, "CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/staff/invitations")
            .with(documentUser(owner, "OWNER"))).andExpect(status().isForbidden());

        assertThat(db.queryForObject("select count(*) from staff_invitations where shop_id=?", Integer.class, shop))
            .isEqualTo(before);
    }

    @Test
    void joiningRevokesOtherSalons() {
        invites.send(shop, address, null, null);
        var first = answer();
        long other = user(slug + "-new@example.org", "OWNER");
        long second = db.queryForObject(
            "insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Studio B',?,'GENTS','ACTIVE') returning id",
            Long.class,
            other,
            slug + "b"
        );
        login(other);
        invites.send(second, address, null, null);
        var last = answer();
        login(customer);
        assertThat(invites.inbox()).hasSize(2);
        invites.answer(first, true);
        assertThat(invites.inbox()).isEmpty();
        assertThatThrownBy(() -> invites.answer(last, true)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(team.mine()).hasSize(1);
        login(other);
        assertThat(invites.list(second).getFirst()).containsEntry("status", "REVOKED");
    }

    int race(long actor, Runnable task) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        Callable<Integer> op = () -> {
            login(actor);
            try {
                barrier.await(5, TimeUnit.SECONDS);
                task.run();
                return 1;
            } catch (GullyGroomException | org.springframework.dao.DataIntegrityViolationException rejected) {
                return 0;
            } finally {
                clear();
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(op);
            var b = pool.submit(op);
            return a.get(15, TimeUnit.SECONDS) + b.get(15, TimeUnit.SECONDS);
        }
    }

    @Test
    void onlyOneAcceptance() throws Exception {
        invites.send(shop, address, null, null);
        var acceptedAnswer=answer();
        assertThat(race(customer, () -> invites.answer(acceptedAnswer, true))).isEqualTo(1);
        login(customer);
        assertThat(team.mine()).hasSize(1);
        assertThatThrownBy(() -> invites.answer(acceptedAnswer, true)).isInstanceOf(
            ResourceNotFoundException.class
        );
        assertThat(db.queryForObject("select role from users where id=?", String.class, customer)).isEqualTo(
            "STAFF"
        );
    }

    @Autowired
    ChairService chairs;

    ChairService.Chair chair(int n) {
        return new ChairService.Chair(n, "Chair " + n, "", staff, "ACTIVE", null);
    }

    @Test
    void capacityAndRaces() throws Exception {
        for (int i = 1; i <= 3; i++) chairs.save(shop, null, chair(i));
        assertThat(race(owner, () -> chairs.save(shop, null, chair(4)))).isEqualTo(1);
        assertThat(chairs.chairs(shop)).hasSize(4);
        assertThatThrownBy(() -> chairs.save(shop, null, chair(5))).isInstanceOf(
            org.springframework.dao.DataIntegrityViolationException.class
        );
        assertThatThrownBy(() -> chairs.save(shop, null, chair(1))).isInstanceOf(
            org.springframework.dao.DataIntegrityViolationException.class
        );
        assertThat(
            race(owner, () -> team.status(shop, staff, new TeamService.Status("INACTIVE", 0L)))
        ).isEqualTo(1);
        assertThat(chairs.chairs(shop)).allMatch(c -> c.get("preferred_staff_id") == null);
    }

    @Autowired
    CatalogService catalog;

    CatalogService.Item item(BigDecimal price, int duration) {
        return new CatalogService.Item(
            "Cut",
            "Description",
            "HAIR",
            price,
            duration,
            5,
            true,
            0,
            "ACTIVE",
            null
        );
    }

    long service() {
        return (Long) catalog.save(shop, null, item(BigDecimal.TEN, 30)).get("id");
    }

    @Test
    void invalidPricesDurationsAndDuplicateNames() {
        assertThatThrownBy(() -> catalog.save(shop, null, item(BigDecimal.TEN.negate(), 30))).isInstanceOf(
            org.springframework.dao.DataIntegrityViolationException.class
        );
        assertThatThrownBy(() -> catalog.save(shop, null, item(BigDecimal.TEN, 241))).isInstanceOf(
            org.springframework.dao.DataIntegrityViolationException.class
        );
        service();
        assertThatThrownBy(this::service).isInstanceOf(
            org.springframework.dao.DataIntegrityViolationException.class
        );
    }

    @Test
    void pricingAndCleanup() {
        var base = ServiceTerms.resolve(BigDecimal.TEN, 30, 5, null, null);
        assertThat(base.price()).isEqualByComparingTo("10");
        assertThat(base.duration()).isEqualTo(30);
        var custom = ServiceTerms.resolve(BigDecimal.TEN, 30, 5, new BigDecimal("123.45"), 45);
        assertThat(custom.price()).isEqualByComparingTo("123.45");
        assertThat(custom.completion(Instant.EPOCH)).isEqualTo(Instant.EPOCH.plusSeconds(2700));
        assertThat(custom.release(Instant.EPOCH)).isEqualTo(Instant.EPOCH.plusSeconds(3000));
    }

    @Autowired
    AssignmentService assignments;

    @Test
    void scopedOverrides() {
        long service = service();
        var link = new AssignmentService.Link(null, 45, true, null);
        assignments.assign(shop, staff, service, link);
        assertThat(assignments.mine(shop, staff).getFirst().terms().duration()).isEqualTo(45);
        long another = db.queryForObject(
            "insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Second',?,'GENTS','ACTIVE') returning id",
            Long.class,
            owner,
            slug + "-b"
        );
        long foreign = (Long) catalog.save(another, null, item(BigDecimal.ONE, 30)).get("id");
        assertThatThrownBy(() -> assignments.assign(shop, staff, foreign, link)).isInstanceOf(
            ResourceNotFoundException.class
        );
        assertThatThrownBy(() ->
            db.update(
                "insert into staff_services(shop_id,staff_id,service_id,active) values(?,?,?,true)",
                shop,
                staff,
                foreign
            )
        ).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        catalog.archive(shop, service, 0);
        assertThat(assignments.mine(shop, staff)).isEmpty();
    }

    @Autowired
    ScheduleService calendar;

    @Autowired
    LeaveService leave;

    @Autowired
    OperationalAvailabilityService availability;

    long sid, cid;
    final LocalDate monday = LocalDate.of(2038, 1, 4);

    Instant at(String time) {
        return monday.atTime(LocalTime.parse(time)).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
    }

    ScheduleService.Window w(String kind, int from, int to) {
        return new ScheduleService.Window(1, null, kind, "", LocalTime.of(from, 0), LocalTime.of(to, 0));
    }

    void prepare() {
        sid = service();
        cid = (Long) chairs.save(shop, null, chair(1)).get("id");
        assignments.assign(shop, staff, sid, new AssignmentService.Link(null, null, true, null));
        long hours = db.queryForObject(
            "insert into shop_business_hours(shop_id,day_of_week) values(?,1) returning id",
            Long.class,
            shop
        );
        db.update(
            "insert into shop_business_intervals(business_hour_id,start_time,end_time) values(?,'09:00','20:00')",
            hours
        );
        calendar.replace(
            shop,
            staff,
            new ScheduleService.Week(0L, List.of(w("SHIFT", 9, 18), w("BREAK", 13, 14)))
        );
    }

    List<String> check(String time) {
        return availability
            .ownerCheck(shop, new OperationalAvailabilityService.Proposal(staff, cid, sid, at(time)))
            .reasons();
    }

    @Test
    void intervals() {
        assertThatThrownBy(() ->
            ScheduleService.validate(List.of(w("SHIFT", 9, 12), w("SHIFT", 11, 15)))
        ).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() ->
            ScheduleService.validate(List.of(w("SHIFT", 9, 12), w("BREAK", 12, 13)))
        ).isInstanceOf(BusinessRuleException.class);
        prepare();
        assertThat(check("12:25")).isEmpty();
        assertThat(check("12:26")).contains("STAFF_ON_BREAK");
        assertThat(check("14:00")).isEmpty();
        assertThat(check("08:00")).contains("SHOP_CLOSED");
        assertThat(check("17:30")).contains("OUTSIDE_WORKING_HOURS");
        chairs.block(shop, cid, new ChairService.Period(at("11:00"), at("12:00"), "repair"));
        assertThat(check("10:30")).contains("CHAIR_UNDER_MAINTENANCE");
        assertThat(check("12:00")).isEmpty();
        calendar.replace(
            shop,
            staff,
            new ScheduleService.Week(
                1L,
                List.of(
                    w("SHIFT", 9, 18),
                    new ScheduleService.Window(1, monday, "OFF", "", LocalTime.MIN, LocalTime.NOON)
                )
            )
        );
        assertThat(check("12:00")).contains("OUTSIDE_WORKING_HOURS");
        team.status(shop, staff, new TeamService.Status("ARCHIVED", 2L));
        assertThat(check("12:00")).contains("STAFF_INACTIVE");
    }

    @Test
    void slotSearchBatchesStaffWindowsAndPreservesDateOverrides() {
        prepare();
        var staffIds = new LinkedHashSet<Long>();
        staffIds.add(staff);
        for (int i = 1; i < 10; i++) {
            long staffUser = user(slug + "-batch-" + i + "@example.org", "STAFF");
            staffIds.add(
                db.queryForObject(
                    """
                    insert into shop_staff(shop_id,user_id,display_name,level,bookable)
                    values(?,?,?,'SENIOR',true) returning id
                    """,
                    Long.class,
                    shop,
                    staffUser,
                    "Batch stylist " + i
                )
            );
        }
        long offStaff = staffIds.stream().skip(1).findFirst().orElseThrow();
        db.update(
            """
            insert into staff_windows(shop_id,staff_id,weekday,kind,starts,ends)
            values(?,?,1,'SHIFT','09:00','18:00'),(?,?,2,'SHIFT','10:00','17:00')
            """,
            shop, offStaff, shop, offStaff
        );
        db.update(
            """
            insert into staff_windows(shop_id,staff_id,weekday,work_date,kind,starts,ends)
            values(?,?,1,?,'OFF','00:00','12:00'),(?,?,1,?,'SHIFT','10:00','15:00')
            """,
            shop, offStaff, monday, shop, staff, monday.plusWeeks(1)
        );
        int[] queries = { 0 };
        var counted = new JdbcTemplate(db.getDataSource()) {
            @Override
            public <T> List<T> query(String sql, RowMapper<T> mapper, Object... args) {
                queries[0]++;
                return super.query(sql, mapper, args);
            }
        };
        var schedules = new ScheduleService(new SalonAccess(counted));
        var single = schedules.windowsForDate(shop, Set.of(staff), monday);
        assertThat(queries[0]).isEqualTo(1);
        assertThat(single.get(staff)).extracting(ScheduleService.Window::kind).containsExactly("SHIFT", "BREAK");
        var batch = schedules.windowsForDate(shop, staffIds, monday);
        assertThat(queries[0]).isEqualTo(2);
        assertThat(batch.get(staff)).isEqualTo(single.get(staff));
        assertThat(batch.get(offStaff)).extracting(ScheduleService.Window::kind).containsExactly("OFF");
        assertThat(schedules.windowsForDate(shop, Set.of(), monday)).isEmpty();
        assertThat(queries[0]).isEqualTo(2);
    }

    @Test
    void slotSearchLoadsIntroductoryEligibilityOnceForAllAvailableTimes() {
        prepare();
        login(user(slug + "-slot-buyer@example.invalid", "CUSTOMER"));
        int[] eligibilityReads = {0};
        var counted = new JdbcTemplate(db.getDataSource()) {
            @Override
            public Map<String, Object> queryForMap(String sql, Object... args) {
                if (sql.contains("introduction_started_at")) eligibilityReads[0]++;
                return super.queryForMap(sql, args);
            }
        };
        var search = new Visits(new SalonAccess(db), allocator, null,
            new PricingService(counted), offers, new SalonOffers(db));
        var quotes = search.slots(new Visits.Search(
            new Allocation.Pick(shop, 0, 0, List.of(sid), Allocation.Mode.AUTO, (Instant) null),
            bookingTime().atZone(ZoneId.of("Asia/Kolkata")).toLocalDate()));
        assertThat(quotes.size()).isGreaterThan(10);
        assertThat(eligibilityReads[0]).isEqualTo(1);
    }

    @Test
    void slotPreviewDoesNotWaitForShopMutationLock() throws Exception {
        prepare();
        long buyer = user(slug + "-nonblocking-buyer@example.invalid", "CUSTOMER");
        var pricing = new PricingService(db);
        try (var locked = Objects.requireNonNull(db.getDataSource()).getConnection();
             var statement = locked.prepareStatement("select id from shops where id=? for update")) {
            locked.setAutoCommit(false);
            statement.setLong(1, shop);
            try (var result = statement.executeQuery()) { assertThat(result.next()).isTrue(); }
            try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
                var preview = workers.submit(() -> pricing.introductoryEligibilityPreview(shop, buyer));
                assertThat(preview.get(2, TimeUnit.SECONDS)).isNotNull();
                var reservation = workers.submit(() -> pricing.introductoryEligibility(shop, buyer));
                Thread.sleep(150);
                assertThat(reservation.isDone()).isFalse();
                locked.rollback();
                assertThat(reservation.get(2, TimeUnit.SECONDS)).isNotNull();
            }
        }
    }

    @Test
    void batchedSlotPreviewEligibilityMatchesLockedReservationDecision() {
        prepare();
        db.update("update shops set introduction_started_at=now() where id=?",shop);
        long buyer=user(slug + "-waiver-preview@example.invalid", "CUSTOMER");
        var pricing=new PricingService(db);
        assertThat(pricing.introductoryEligibilityPreview(shop,buyer))
            .isEqualTo(pricing.introductoryEligibility(shop,buyer));
        login(buyer);
        visits.hold(request(false));
        assertThat(pricing.introductoryEligibilityPreview(shop,buyer))
            .isEqualTo(pricing.introductoryEligibility(shop,buyer));
    }

    @Test
    void tracedSlotContextAndBusyRangesMatchRegularSearch() {
        prepare();
        long extra=((Number)catalog.save(shop,null,new CatalogService.Item(
            "Trim","Description","HAIR",BigDecimal.TEN,30,5,true,1,"ACTIVE",null)).get("id")).longValue();
        assignments.assign(shop,staff,extra,new AssignmentService.Link(null,null,true,null));
        login(user(slug + "-traced-slot@example.invalid", "CUSTOMER"));
        var input=new Visits.Search(new Allocation.Pick(shop,0,0,List.of(sid,extra),Allocation.Mode.AUTO,(Instant)null),
            bookingTime().atZone(ZoneId.of("Asia/Kolkata")).toLocalDate());
        var regular=visits.slots(input);
        assertThat(regular).isNotEmpty();
        SlotTrace.begin();
        try { assertThat(visits.slots(input)).isEqualTo(regular); }
        finally { SlotTrace.finish(200); }
    }

    @Test
    void partialLeave() {
        prepare();
        db.update("update shop_staff set user_id=? where id=?", customer, staff);
        login(customer);
        var p = new LeaveService.Request(at("10:00"), at("11:00"), "Personal");
        leave.create(shop, staff, p, false);
        long id = (Long) leave.list(shop, staff).getFirst().get("id");
        login(owner);
        assertThat(check("10:00")).isEmpty();
        leave.review(shop, id, new LeaveService.Review(0L, "APPROVED", "OK"));
        assertThat(check("10:00")).contains("STAFF_ON_LEAVE");
        assertThat(check("11:00")).isEmpty();
        assertThatThrownBy(() -> leave.create(shop, staff, p, true)).isInstanceOf(
            org.springframework.dao.DataIntegrityViolationException.class
        );
        login(customer);
        assertThatThrownBy(() -> leave.cancel(shop, staff, id, 0)).isInstanceOf(ConflictException.class);
    }

    @Test
    void publicProjection() throws Exception {
        prepare();
        clear();
        mvc.perform(get("/api/v1/shops/" + slug + "/staff"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].display_name").value("Owner"))
            .andExpect(jsonPath("$[0].user_id").doesNotExist())
            .andExpect(jsonPath("$[0].email").doesNotExist());
        login(owner);
        catalog.archive(shop, sid, 0);
        clear();
        mvc.perform(get("/api/v1/shops/" + slug + "/services"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void previousSchemaUpgradesWithExistingInvites() {
        var source = db.getDataSource();
        var prior = org.flywaydb.core.Flyway.configure()
            .dataSource(source)
            .schemas("phase03")
            .target("3")
            .load();
        prior.migrate();
        db.update(
            "insert into phase03.users(email,password_hash,role,account_status) values('legacy@example.invalid','disabled','OWNER','ACTIVE')"
        );
        db.update(
            "insert into phase03.staff_invitations(id,email,invited_by_user_id,token_hash,status,expires_at) values(gen_random_uuid(),'invited@example.invalid',1,'legacy','PENDING',now())"
        );
        var upgrade = org.flywaydb.core.Flyway.configure().dataSource(source).schemas("phase03").load();
        upgrade.migrate();
        upgrade.validate();
        assertThat(
            db.queryForObject(
                "select count(*) from phase03.staff_invitations where not membership",
                Integer.class
            )
        ).isOne();
    }

    @Test
    void developmentFixturesAreRepeatable() {
        var seed = new DevelopmentSalon(db);
        seed.run(null);
        seed.run(null);
        assertThat(
            db.queryForObject(
                "select count(*) from shop_chairs c join shops s on s.id=c.shop_id where s.slug='royal-barber-dev'",
                Integer.class
            )
        ).isEqualTo(3);
    }

    @Test
    void invitationDeliveryFailureLeavesRecoverableState() {
        doThrow(new IllegalStateException()).when(mail).send(any());
        UUID invitation=invites.send(shop, address, null, null);
        db.update("update staff_invitation_email_jobs set next_attempt_at=now()+interval '1 day' where invitation<>? and status='QUEUED'",invitation);
        invitationOutbox.deliverOne();
        assertThat(invites.list(shop).getFirst())
            .containsEntry("status", "PENDING")
            .doesNotContainKey("token_hash");
        assertThat(db.queryForObject("""
            select status from staff_invitation_email_jobs where invitation=?
            """,String.class,invitation)).isEqualTo("REVIEW");
    }

    @Test
    void invitationAndEncryptedJobCommitTogether() {
        UUID id=invites.send(shop,address,null,null);
        assertThat(db.queryForObject("select count(*) from staff_invitations where id=? and status='PENDING'",
            Integer.class,id)).isEqualTo(1);
        var job=db.queryForMap("select ciphertext,nonce,otp_generation,status from staff_invitation_email_jobs where invitation=?",id);
        assertThat((byte[])job.get("ciphertext")).isNotEmpty();
        assertThat((byte[])job.get("nonce")).hasSize(12);
        assertThat(job).containsEntry("status","QUEUED");
        assertThat(db.queryForObject("select token_hash from staff_invitations where id=?",String.class,id))
            .startsWith("otp:");
        verify(mail,never()).send(any());
    }

    @Test
    void invitationAndEmailJobRollBackTogether() {
        var transaction=new TransactionTemplate(transactions);
        assertThatThrownBy(() -> transaction.execute(t -> {
            invites.send(shop,address,null,null);
            throw new IllegalStateException("synthetic rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(db.queryForObject("select count(*) from staff_invitations where email=? and membership",
            Integer.class,address)).isZero();
        assertThat(db.queryForObject("""
            select count(*) from staff_invitation_email_jobs j join staff_invitations i on i.id=j.invitation
            where i.email=?
            """,Integer.class,address)).isZero();
        verify(mail,never()).send(any());
    }

    @Test
    void fiveWrongCodesExhaustGenerationWithoutRollingBackCounter() {
        UUID id=invites.send(shop,address,null,null);
        login(customer);
        var wrong=new InvitationService.Answer(id,"999999","Stylist");
        if (wrong.otp().equals(answer().otp())) wrong=new InvitationService.Answer(id,"888888","Stylist");
        var rejected=wrong;
        for (int n=0;n<5;n++) assertThatThrownBy(() -> invites.answer(rejected,true))
            .isInstanceOf(ResourceNotFoundException.class);
        assertThat(db.queryForObject("select otp_failed_attempts from staff_invitations where id=?",
            Integer.class,id)).isEqualTo(5);
        assertThatThrownBy(() -> invites.answer(answer(),true)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(db.queryForObject("select status from staff_invitation_email_jobs where invitation=?",
            String.class,id)).isEqualTo("SKIPPED");
    }

    @Test
    void resendKeepsInvitationExpiryAndSuppressesOldPayload() {
        UUID id=invites.send(shop,address,null,null);
        var original=answer();
        Timestamp expiry=db.queryForObject("select expires_at from staff_invitations where id=?",Timestamp.class,id);
        assertThatThrownBy(() -> invites.send(shop,null,id,0L)).isInstanceOf(RateLimitExceededException.class);
        db.update("update staff_invitations set otp_issued_at=now()-interval '61 seconds' where id=?",id);
        invites.send(shop,null,id,0L);
        assertThat(db.queryForObject("select expires_at from staff_invitations where id=?",Timestamp.class,id))
            .isEqualTo(expiry);
        assertThat(db.queryForObject("select count(*) from staff_invitation_email_jobs where invitation=? and status='SKIPPED' and ciphertext is null",
            Integer.class,id)).isEqualTo(1);
        login(customer);
        assertThatThrownBy(() -> invites.answer(original,true)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void invalidatedLegacyInvitationCanBeReissuedByCurrentOwner() {
        UUID legacy=UUID.randomUUID();
        db.update("""
            insert into staff_invitations(id,membership,shop_id,email,invited_by_user_id,
              token_hash,status,expires_at,legacy_invalidated_at,invited_name)
            values(?,true,?,?,?,'legacy-invalidated:' || ?,'EXPIRED',now()-interval '1 day',now(),'Stylist')
            """,legacy,shop,address,owner,legacy.toString());
        UUID fresh=invites.reissue(shop,legacy,0);
        assertThat(fresh).isNotEqualTo(legacy);
        assertThat(db.queryForObject("select status from staff_invitations where id=?",String.class,fresh))
            .isEqualTo("PENDING");
        assertThat(db.queryForObject("select count(*) from staff_invitation_email_jobs where invitation=?",
            Integer.class,fresh)).isEqualTo(1);
        login(customer);
        assertThatThrownBy(() -> invites.reissue(shop,legacy,0)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void staffCanResendOnlyOwnVerifiedEmailInvitation() {
        UUID id=invites.send(shop,address,null,null);
        db.update("update staff_invitations set otp_issued_at=now()-interval '61 seconds' where id=?",id);
        login(customer);
        invites.resendOwn(id);
        assertThat(db.queryForObject("select otp_generation from staff_invitations where id=?",Long.class,id))
            .isEqualTo(2L);
        db.update("update users set email_verified=false where id=?",customer);
        assertThatThrownBy(() -> invites.resendOwn(id)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void acceptedDeliveryScrubsRecoverableOtp() {
        when(mail.send(any())).thenReturn(new DeliveryResult(true,"fixture","provider-fixture"));
        UUID id=invites.send(shop,address,null,null);
        db.update("update staff_invitation_email_jobs set next_attempt_at=now()+interval '1 day' where invitation<>? and status='QUEUED'",id);
        assertThat(invitationOutbox.deliverOne()).isTrue();
        assertThat(db.queryForMap("select status,ciphertext,nonce from staff_invitation_email_jobs where invitation=?",id))
            .containsEntry("status","ACCEPTED").containsEntry("ciphertext",null).containsEntry("nonce",null);
        verify(mail,times(1)).send(any());
    }

    @Test
    void expiredOtpJobIsSuppressedAndScrubbed() {
        UUID id=invites.send(shop,address,null,null);
        db.update("update staff_invitation_email_jobs set created_at=now()-interval '1 year' where invitation=?",id);
        db.update("""
            update staff_invitations set otp_issued_at=now()-interval '20 minutes',
              otp_expires_at=now()-interval '10 minutes' where id=?
            """,id);
        invitationOutbox.recoverAndScrub();
        assertThat(db.queryForMap("select status,ciphertext,nonce from staff_invitation_email_jobs where invitation=?",id))
            .containsEntry("status","SKIPPED").containsEntry("ciphertext",null).containsEntry("nonce",null);
        verify(mail,never()).send(any());
    }

    @Test
    void duplicateDeliveryEventCannotBeQueued() {
        UUID id=invites.send(shop,address,null,null);
        assertThatThrownBy(() -> invitationOutbox.queueOtp(id,1,"INVITE",address,"000001",
            Timestamp.from(Instant.now().plusSeconds(600))))
            .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(db.queryForObject("select count(*) from staff_invitation_email_jobs where invitation=?",
            Integer.class,id)).isEqualTo(1);
    }

    @Test
    void explicitProviderRejectionRetriesSameGenerationOnly() {
        when(mail.send(any())).thenReturn(new DeliveryResult(false,null,"fixture"))
            .thenReturn(new DeliveryResult(true,"fixture-accepted","fixture"));
        UUID id=invites.send(shop,address,null,null);
        db.update("update staff_invitation_email_jobs set next_attempt_at=now()+interval '1 day' where invitation<>? and status='QUEUED'",id);
        assertThat(invitationOutbox.deliverOne()).isTrue();
        assertThat(db.queryForMap("select status,attempts,otp_generation from staff_invitation_email_jobs where invitation=?",id))
            .containsEntry("status","QUEUED").containsEntry("attempts",1);
        db.update("update staff_invitation_email_jobs set next_attempt_at=now()-interval '1 second' where invitation=?",id);
        assertThat(invitationOutbox.deliverOne()).isTrue();
        assertThat(db.queryForMap("select status,attempts,otp_generation,ciphertext from staff_invitation_email_jobs where invitation=?",id))
            .containsEntry("status","ACCEPTED").containsEntry("attempts",2)
            .containsEntry("otp_generation",1L).containsEntry("ciphertext",null);
        verify(mail,times(2)).send(any());
    }

    @Test
    void weeklyOffAndHoliday() {
        prepare();
        var tuesday = at("11:00").plus(Duration.ofDays(1));
        assertThat(
            availability
                .evaluate(shop, new OperationalAvailabilityService.Proposal(staff, cid, sid, tuesday))
                .reasons()
        ).contains("OUTSIDE_WORKING_HOURS", "SHOP_CLOSED");
        db.update(
            "insert into shop_holidays(id,shop_id,start_date,end_date,closed,reason) values(gen_random_uuid(),?,?,?,true,'Closed')",
            shop,
            monday,
            monday
        );
        assertThat(check("11:00")).contains("SHOP_CLOSED");
    }

    @Test
    void invitationsRequireMatchingVerifiedEmailAndThrottle() {
        invites.send(shop, address, null, null);
        assertThatThrownBy(() -> invites.answer(answer(), true)).isInstanceOf(
            ResourceNotFoundException.class
        );
        db.update("update users set email_verified=false where id=?", customer);
        login(customer);
        for (int i = 0; i < 20; i++) assertThatThrownBy(() -> invites.answer(answer(), true)).isInstanceOf(
            ResourceNotFoundException.class
        );
        assertThatThrownBy(() -> invites.answer(answer(), true)).isInstanceOf(
            RateLimitExceededException.class
        );
        assertThat(team.mine()).isEmpty();
    }

    @Test
    void approvalCancellationRace() throws Exception {
        db.update("update shop_staff set user_id=? where id=?", customer, staff);
        login(customer);
        leave.create(shop, staff, new LeaveService.Request(at("10:00"), at("13:00"), "Time off"), false);
        var row = leave.list(shop, staff).getFirst();
        long id = (Long) row.get("id");
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = pool.invokeAll(
                List.<Callable<Boolean>>of(
                    () -> {
                        login(customer);
                        try {
                            barrier.await(5, TimeUnit.SECONDS);
                            leave.cancel(shop, staff, id, 0);
                            return true;
                        } catch (ConflictException conflict) {
                            return false;
                        } finally {
                            clear();
                        }
                    },
                    () -> {
                        login(owner);
                        try {
                            barrier.await(5, TimeUnit.SECONDS);
                            leave.review(shop, id, new LeaveService.Review(0L, "APPROVED", "ok"));
                            return true;
                        } catch (ConflictException conflict) {
                            return false;
                        } finally {
                            clear();
                        }
                    }
                )
            );
            assertThat(results.get(0).get()).isNotEqualTo(results.get(1).get());
        }
        assertThat(Responses.Leave.from(leave.list(shop, staff).getFirst()).version()).isEqualTo(1L);
    }

    @Test
    void cannotApproveOwnLeave() {
        leave.create(shop, staff, new LeaveService.Request(at("10:00"), at("12:00"), "Time off"), false);
        long id = (Long) leave.list(shop, staff).getFirst().get("id");
        assertThatThrownBy(() ->
            leave.review(shop, id, new LeaveService.Review(0L, "APPROVED", "ok"))
        ).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void imageValidationAndVisibility() throws Exception {
        long id = service();
        assertThatThrownBy(() -> catalog.upload(shop, id, 0, new byte[] { 1, 2, 3 })).isInstanceOf(
            BusinessRuleException.class
        );
        var output = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(3, 3, 1), "png", output);
        catalog.upload(shop, id, 0, output.toByteArray());
        clear();
        String url = "/api/v1/shops/" + slug + "/services/" + id + "/image";
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        login(owner);
        catalog.archive(shop, id, 1);
        clear();
        mvc.perform(get(url)).andExpect(status().isNotFound());
    }

    @Autowired
    Visits visits;
    @Autowired
    PricingService pricingService;

    @Autowired
    Allocation allocator;

    Instant bookingTime() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"))
            .with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.MONDAY))
            .atTime(10, 0)
            .atZone(ZoneId.of("Asia/Kolkata"))
            .toInstant();
    }

    Visits.Hold request(boolean instant) {
        var q = visits.quote(
            new Allocation.Pick(shop, 0, 0, List.of(sid), Allocation.Mode.AUTO, bookingTime())
        );
        return new Visits.Hold(
            UUID.randomUUID(),
            q.pick(),
            q.price(),
            q.release(),
            instant,
            "notes",
            q.token(),
            q.additional()
        );
    }

    @Test
    void bookingHold() {
        prepare();
        login(user(slug + "buyer@example.invalid", "CUSTOMER"));
        var h = request(false);
        assertThat(h.token()).isEqualTo(500);
        assertThat(visits.hold(h)).isEqualTo(visits.hold(h));
        assertThat(
            db.queryForObject("select count(*) from visit_items where visit=?", Integer.class, h.id())
        ).isOne();
        assertThatThrownBy(() -> request(false)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void manualApproval() {
        prepare();
        long buyer = user(slug + "buyer@example.invalid", "CUSTOMER");
        login(buyer);
        var h = request(false);
        visits.hold(h);
        assertThatThrownBy(() -> visits.action(h.id(), "approve", null)).isInstanceOf(
            AccessDeniedException.class
        );
        login(owner);
        assertThat(visits.action(h.id(), "approve", null)).isEqualTo(Map.of("state", "PAY"));
        assertThatThrownBy(() -> visits.action(h.id(), "finish", null)).isInstanceOf(RuntimeException.class);
    }

    @MockitoBean
    RazorpayGateway gateway;

    @Autowired
    VisitPayments payments;

    @Autowired
    VisitCheckinOtp checkinOtp;
    @Autowired
    CustomerReferrals referrals;
    @Autowired
    OfferCampaigns offers;
    @Autowired SalonReferrals salonReferrals;

    @Autowired
    CancellationPolicyService cancellationPolicies;

    String sign(byte[] bytes) throws Exception {
        var mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec("fixture".getBytes(), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(bytes));
    }

    String issueCheckinCode(UUID visit) {
        long buyer=db.queryForObject("select customer from gg_visits where id=?",Long.class,visit);
        db.update("update users set mobile_e164=?,mobile_verified=true where id=?",
            "+1555"+String.format(Locale.ROOT,"%08d",buyer),buyer);
        db.update("update visit_checkin_otps set created=now()-interval '2 minutes' where visit=?",visit);
        login(buyer);
        String code=(String)checkinOtp.issue(visit).get("devCode");
        assertThat(code).matches("[0-9]{6}");
        login(owner);
        return code;
    }

    Visits.Hold ordered() {
        prepare();
        visits.policy(shop, true);
        login(user(slug + "buyer@example.invalid", "CUSTOMER"));
        var h = request(true);
        visits.hold(h);
        gateway.key = "rzp_test_fixture";
        gateway.secret = "fixture";
        gateway.hook = "fixture";
        String order = "order_" + shop;
        when(gateway.create(h.id(), 500)).thenReturn(
            (Map) Map.of("id", order, "amount", 500, "currency", "INR")
        );
        visits.action(h.id(), "order", null);
        return h;
    }

    Map<String, Object> payment(String status, int amount) {
        return Map.of(
            "id",
            "pay_" + shop,
            "order_id",
            "order_" + shop,
            "amount",
            amount,
            "currency",
            "INR",
            "status",
            status,
            "amount_refunded",
            0
        );
    }

    String state(UUID id) {
        return db.queryForObject("select state from gg_visits where id=?", String.class, id);
    }

    @Test
    void signedPayment() throws Exception {
        var h = ordered();
        String order = "order_" + shop,
            pid = "pay_" + shop;
        var cb = new VisitPayments.Callback(order, pid, sign((order + "|" + pid).getBytes()));
        assertThatThrownBy(() ->
            payments.verify(h.id(), new VisitPayments.Callback(order, pid, "bad"))
        ).isInstanceOf(RuntimeException.class);
        doReturn(payment("failed", 500), payment("captured", 499), payment("captured", 500))
            .when(gateway)
            .fetch(pid);
        payments.verify(h.id(), cb);
        payments.verify(h.id(), cb);
        assertThat(state(h.id())).isEqualTo("PAY");
        payments.verify(h.id(), cb);
        assertThat(state(h.id())).isEqualTo("CONFIRMED");
        assertThat(db.queryForObject("select count(*) from financial_journals where event_key=?", Integer.class, "capture:" + pid)).isOne();
        assertThat(db.queryForObject("select coalesce(sum(e.amount_paise),0)::bigint from financial_entries e join financial_journals j on j.id=e.journal_id where j.event_key=? and e.account='COMMISSION_DEFERRED' and e.side='CR'", Long.class, "capture:" + pid)).isEqualTo(500L);
        assertThat(db.queryForObject("select count(*) from financial_entries e join financial_journals j on j.id=e.journal_id where j.event_key=? and e.account='COMMISSION_REVENUE'", Integer.class, "capture:" + pid)).isZero();
        assertThat(db.queryForObject("select count(*) from financial_entries e join financial_journals j on j.id=e.journal_id where j.event_key=? and e.account='SALON_PAYABLE'", Integer.class, "capture:" + pid)).isZero();
        assertThat(db.queryForObject("""
            select sum(e.amount_paise) filter(where side='DR')=sum(e.amount_paise) filter(where side='CR')
            from financial_entries e join financial_journals j on j.id=e.journal_id where j.event_key=?
            """, Boolean.class, "capture:" + pid)).isTrue();
        var raw = new tools.jackson.databind.ObjectMapper().writeValueAsBytes(
            Map.of(
                "event",
                "payment.failed",
                "payload",
                Map.of("payment", Map.of("entity", payment("failed", 500)))
            )
        );
        payments.webhook(raw, sign(raw));
        assertThat(payments.webhook(raw, sign(raw))).isEqualTo(Map.of("duplicate", true));
        assertThat(state(h.id())).isEqualTo("CONFIRMED");
    }

    @Test
    void concurrentPaymentVerificationPostsOneCaptureJournal() throws Exception {
        var h = ordered();
        long buyer = db.queryForObject("select customer from gg_visits where id=?", Long.class, h.id());
        String pid = "pay_" + shop, order = "order_" + shop;
        var callback = new VisitPayments.Callback(order, pid, sign((order + "|" + pid).getBytes()));
        doReturn(payment("captured", 500)).when(gateway).fetch(pid);
        var pool = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try {
            Callable<Object> verify = () -> {
                login(buyer);
                try {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Workers did not start together");
                    return payments.verify(h.id(), callback);
                } finally { SecurityContextHolder.clearContext(); }
            };
            var first = pool.submit(verify);
            var second = pool.submit(verify);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(first.get(30, TimeUnit.SECONDS)).isEqualTo(second.get(30, TimeUnit.SECONDS));
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
        assertThat(state(h.id())).isEqualTo("CONFIRMED");
        assertThat(db.queryForObject("select count(*) from visit_attempts where payment=? and status='CAPTURED'", Integer.class, pid)).isOne();
        assertThat(db.queryForObject("select count(*) from financial_journals where event_key=?", Integer.class, "capture:" + pid)).isOne();
    }

    @Test
    void webhookAndCustomerVerificationPostOneCaptureJournal() throws Exception {
        var hold = ordered();
        long buyer = db.queryForObject("select customer from gg_visits where id=?", Long.class, hold.id());
        String paymentId = "pay_" + shop, order = "order_" + shop;
        var callback = new VisitPayments.Callback(order, paymentId,
            sign((order + "|" + paymentId).getBytes()));
        doReturn(payment("captured", 500)).when(gateway).fetch(paymentId);
        byte[] raw = new tools.jackson.databind.ObjectMapper().writeValueAsBytes(Map.of(
            "event", "payment.captured", "payload", Map.of("payment", Map.of("entity", payment("captured", 500)))));
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var customer = pool.submit(() -> {
                login(buyer);
                try {
                    start.await(10, TimeUnit.SECONDS);
                    return payments.verify(hold.id(), callback);
                } finally { clear(); }
            });
            var webhook = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return payments.webhook(raw, sign(raw));
            });
            assertThat(customer.get(20, TimeUnit.SECONDS)).isEqualTo(Map.of("received", true));
            assertThat(webhook.get(20, TimeUnit.SECONDS)).isEqualTo(Map.of("ok", true));
        }
        assertThat(state(hold.id())).isEqualTo("CONFIRMED");
        assertThat(db.queryForObject("select count(*) from visit_attempts where payment=? and status='CAPTURED'",
            Integer.class, paymentId)).isOne();
        assertThat(db.queryForObject("select count(*) from financial_journals where event_key=?",
            Integer.class, "capture:" + paymentId)).isOne();
    }

    @Test
    void journalPersistenceFailureRollsBackPaymentCapture() throws Exception {
        var h = ordered();
        String pid = "pay_" + shop, order = "order_" + shop;
        var callback = new VisitPayments.Callback(order, pid, sign((order + "|" + pid).getBytes()));
        doReturn(payment("captured", 500)).when(gateway).fetch(pid);
        db.execute("create function phase07_reject_capture_journal() returns trigger language plpgsql as $$ begin raise exception 'test-only capture journal failure'; end $$");
        db.execute("create trigger phase07_reject_capture_journal before insert on financial_journals for each row when (NEW.event_key = 'capture:" + pid
                + "') execute function phase07_reject_capture_journal()");
        try {
            assertThatThrownBy(() -> payments.verify(h.id(), callback)).isInstanceOf(RuntimeException.class);
        } finally {
            db.execute("drop trigger phase07_reject_capture_journal on financial_journals");
            db.execute("drop function phase07_reject_capture_journal()");
        }
        assertThat(state(h.id())).isEqualTo("PAY");
        assertThat(db.queryForObject("select payment from gg_visits where id=?", String.class, h.id())).isNull();
        assertThat(db.queryForObject("select count(*) from visit_attempts where payment=?", Integer.class, pid)).isZero();
        assertThat(db.queryForObject("select count(*) from financial_journals where event_key=?", Integer.class, "capture:" + pid)).isZero();
    }

    @Test
    void advanceRevenueIsRecognizedOnlyAfterServiceCompletion() throws Exception {
        UUID id = completeLinkedReviewVisit();
        assertThat(state(id)).isEqualTo("DONE");
        assertThat(db.queryForObject("select count(*) from financial_journals where event_key=?", Integer.class, "earned:pay_" + shop)).isOne();
        assertThat(db.queryForObject("""
            select coalesce(sum(e.amount_paise),0)::bigint from financial_entries e
            join financial_journals j on j.id=e.journal_id
            where j.event_key=? and e.account='COMMISSION_REVENUE' and e.side='CR'
            """, Long.class, "earned:pay_" + shop)).isEqualTo(500L);
    }

    private UUID completedFullOnlineVisitForIncident() throws Exception {
        PricingService target = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(pricingService);
        boolean previous = target.fullOnlineEnabled;
        target.fullOnlineEnabled = true;
        try {
            prepare();
            db.update("update pricing_policies set payment_mode='FULL_ONLINE' where shop_id=?", shop);
            visits.policy(shop, true);
            login(user(slug + "incident-buyer@example.invalid", "CUSTOMER"));
            var hold = request(true);
            visits.hold(hold);
            gateway.key = "rzp_test_fixture"; gateway.secret = "fixture"; gateway.hook = "fixture";
            String order = "order_" + shop, paymentId = "pay_" + shop;
            when(gateway.create(hold.id(), 1000)).thenReturn((Map) Map.of(
                "id", order, "amount", 1000, "currency", "INR"));
            visits.action(hold.id(), "order", null);
            doReturn(payment("captured", 1000)).when(gateway).fetch(paymentId);
            payments.verify(hold.id(), new VisitPayments.Callback(order, paymentId,
                sign((order + "|" + paymentId).getBytes())));
            db.update("update shop_staff set user_id=? where id=?", customer, staff);
            login(owner);
            var actions = new VisitActions(new SalonAccess(db), allocator,
                Clock.fixed(bookingTime(), ZoneOffset.UTC), payments,
                new CancellationPolicyService(db), new FinancialLedger(db), checkinOtp,
                referrals, offers, salonReferrals);
            String code = issueCheckinCode(hold.id());
            new TransactionTemplate(transactions).executeWithoutResult(tx ->
                actions.apply(hold.id(), "checkin", new Visits.Decision("checkin", null, code), 10));
            for (String action : List.of("start", "finish"))
                new TransactionTemplate(transactions).executeWithoutResult(tx ->
                    actions.apply(hold.id(), action, null, 10));
            assertThat(state(hold.id())).isEqualTo("DONE");
            assertThat(db.queryForObject("select salon_amount_paise from gg_visits where id=?",
                Long.class, hold.id())).isPositive();
            return hold.id();
        } finally {
            target.fullOnlineEnabled = previous;
        }
    }

    @Test
    void incidentDetectionHonorsDoneGraceAndAuthoritativePayment() throws Exception {
        UUID visit = completedFullOnlineVisitForIncident();
        var worker = new FinancialIncidentWorker(db);
        worker.detectMissingSettlements();
        assertThat(db.queryForObject("select count(*) from financial_reconciliation_incidents where visit=?",
            Integer.class,visit)).isZero();
        db.update("update visit_history set recorded=clock_timestamp()-interval '16 minutes' where visit=? and state='DONE'", visit);
        worker.detectMissingSettlements();
        worker.detectMissingSettlements();
        assertThat(db.queryForObject("select count(*) from financial_reconciliation_incidents where visit=?",
            Integer.class,visit)).isOne();
        assertThat(db.queryForMap("select payment,kind,status from financial_reconciliation_incidents where visit=?",visit))
            .containsEntry("payment","pay_"+shop).containsEntry("kind","MISSING_SETTLEMENT")
            .containsEntry("status","OPEN");
    }

    @Test
    void incidentConcurrentScansCreateOneIncidentAndOneAlertPerEligibleAdmin() throws Exception {
        UUID visit = completedFullOnlineVisitForIncident();
        db.update("update visit_history set recorded=clock_timestamp()-interval '16 minutes' where visit=? and state='DONE'", visit);
        long admin = user(slug+"incident-admin@example.invalid","ADMIN");
        db.update("insert into admin_allowlist(email) select email from users where id=?",admin);
        db.update("insert into admin_mfa_credentials(user_id,encrypted_secret,enabled) values(?,'synthetic',true)",admin);
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = pool.submit(() -> { start.await(); new FinancialIncidentWorker(db).scan(); return true; });
            var second = pool.submit(() -> { start.await(); new FinancialIncidentWorker(db).scan(); return true; });
            start.countDown();
            assertThat(first.get(30,TimeUnit.SECONDS)).isTrue();
            assertThat(second.get(30,TimeUnit.SECONDS)).isTrue();
        } finally { start.countDown(); pool.shutdownNow(); }
        assertThat(db.queryForObject("select count(*) from financial_reconciliation_incidents where visit=?",
            Integer.class,visit)).isOne();
        assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and recipient=? and event='RECONCILIATION_MISSING_SETTLEMENT'",
            Integer.class,visit,admin)).isOne();
    }

    @Test
    void incidentRemainsOpenAndSuppressesNewAlertWhileRefundBlocks() throws Exception {
        UUID visit = completedFullOnlineVisitForIncident();
        db.update("update visit_history set recorded=clock_timestamp()-interval '16 minutes' where visit=? and state='DONE'", visit);
        var worker = new FinancialIncidentWorker(db);
        worker.detectMissingSettlements();
        assertThat(db.queryForObject("select count(*) from financial_reconciliation_incidents where visit=?",
            Integer.class,visit)).isOne();
        long admin = user(slug+"blocked-admin@example.invalid","ADMIN");
        db.update("insert into admin_allowlist(email) select email from users where id=?",admin);
        db.update("insert into admin_mfa_credentials(user_id,encrypted_secret,enabled) values(?,'synthetic',true)",admin);
        db.update("insert into visit_refunds(payment,visit,amount,status,reason) values(?,?,100,'REVIEW','Synthetic hold')",
            "pay_"+shop,visit);
        worker.fanoutAdministrators();
        assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and recipient=? and event='RECONCILIATION_MISSING_SETTLEMENT'",
            Integer.class,visit,admin)).isZero();
        assertThat(db.queryForObject("select status from financial_reconciliation_incidents where visit=?",
            String.class,visit)).isEqualTo("OPEN");
        db.update("update visit_refunds set status='FAILED' where payment=?","pay_"+shop);
        db.update("insert into payment_disputes(provider_id,payment,visit,amount_paise,currency,status) values(?,?,?,100,'INR','OPEN')",
            "dsp_incident_"+shop,"pay_"+shop,visit);
        worker.fanoutAdministrators();
        assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and recipient=? and event='RECONCILIATION_MISSING_SETTLEMENT'",
            Integer.class,visit,admin)).isZero();
        db.update("update payment_disputes set status='CLOSED' where provider_id=?","dsp_incident_"+shop);
        worker.fanoutAdministrators();
        worker.fanoutAdministrators();
        assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and recipient=? and event='RECONCILIATION_MISSING_SETTLEMENT'",
            Integer.class,visit,admin)).isOne();
    }

    private UUID verifiedPaymentForDelivery() throws Exception {
        var hold = ordered();
        String paymentId = "pay_" + shop, order = "order_" + shop;
        doReturn(payment("captured", 500)).when(gateway).fetch(paymentId);
        payments.verify(hold.id(), new VisitPayments.Callback(order, paymentId,
            sign((order + "|" + paymentId).getBytes())));
        db.update("update booking_inbox set retry_at=now()+interval '1 day' where delivery='PENDING'");
        db.update("update booking_inbox set retry_at=now() where visit=? and event='PAYMENT_VERIFIED' and audience='CUSTOMER'",
            hold.id());
        return hold.id();
    }

    @Test
    void uncertainFinancialEmailAndExpiredClaimRemainInReview() throws Exception {
        UUID visit = verifiedPaymentForDelivery();
        long id = db.queryForObject("select id from booking_inbox where visit=? and event='PAYMENT_VERIFIED' and audience='CUSTOMER'",
            Long.class, visit);
        var worker = new VisitNotifications(new SalonAccess(db), mail);
        worker.site="https://qa.example.invalid";
        doThrow(new IllegalStateException("synthetic provider timeout")).when(mail).send(any());
        assertThat(worker.deliver()).isTrue();
        assertThat(db.queryForMap("select delivery,delivery_reason from booking_inbox where id=?",id))
            .containsEntry("delivery","REVIEW").containsEntry("delivery_reason","UNKNOWN_PROVIDER_OUTCOME");
        clearInvocations(mail);
        assertThat(worker.deliver()).isFalse();
        verify(mail,never()).send(any());
        db.update("update booking_inbox set delivery='SENDING',claim=gen_random_uuid(),retry_at=now()-interval '1 minute' where id=?",id);
        assertThat(new VisitNotifications(new SalonAccess(db),mail).recoverExpiredFinancialClaims()).isPositive();
        assertThat(db.queryForMap("select delivery,delivery_reason from booking_inbox where id=?",id))
            .containsEntry("delivery","REVIEW").containsEntry("delivery_reason","LEASE_EXPIRED");
    }

    @Test
    void explicitFinancialEmailRejectionRetainsBoundedRetry() throws Exception {
        UUID visit = verifiedPaymentForDelivery();
        long id = db.queryForObject("select id from booking_inbox where visit=? and event='PAYMENT_VERIFIED' and audience='CUSTOMER'",
            Long.class, visit);
        var worker = new VisitNotifications(new SalonAccess(db), mail);
        worker.site="https://qa.example.invalid";
        when(mail.send(any())).thenReturn(new DeliveryResult(false,null,"synthetic"));
        assertThat(worker.deliver()).isTrue();
        assertThat(db.queryForMap("select delivery,attempts from booking_inbox where id=?",id))
            .containsEntry("delivery","PENDING").containsEntry("attempts",1);
    }

    @Test
    void uncertainSettlementDigestEmailAndExpiredClaimRemainInReview() {
        var hold = ordered();
        String paymentId = "pay_" + shop;
        db.update("insert into visit_attempts(payment,visit,status,amount) values(?,?,'CAPTURED',500)",
            paymentId,hold.id());
        var day = LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1);
        var updated = day.atTime(12,0).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        db.update("""
            insert into settlement_items(visit,payment,amount_paise,idempotency_key,status,updated)
            values(?,?,12500,?,'SETTLED',?)
            """,hold.id(),paymentId,"be7-digest-"+hold.id(),Timestamp.from(updated));
        settlementDigestWorker.generate(day);
        long id = db.queryForObject("select id from settlement_digest where shop=? and report_day=?",
            Long.class,shop,java.sql.Date.valueOf(day));
        db.update("update settlement_digest set retry_at=now()+interval '1 day' where delivery='PENDING' and id<>?",id);
        doThrow(new IllegalStateException("synthetic provider timeout")).when(mail).send(any());
        assertThat(settlementDigestWorker.deliverOne()).isTrue();
        assertThat(db.queryForMap("select delivery,delivery_reason from settlement_digest where id=?",id))
            .containsEntry("delivery","REVIEW").containsEntry("delivery_reason","UNKNOWN_PROVIDER_OUTCOME");
        db.update("update settlement_digest set delivery='SENDING',claim=gen_random_uuid(),retry_at=now()-interval '1 minute' where id=?",id);
        assertThat(new SettlementDigestWorker(db,mail).recoverExpiredClaims()).isPositive();
        assertThat(db.queryForMap("select delivery,delivery_reason from settlement_digest where id=?",id))
            .containsEntry("delivery","REVIEW").containsEntry("delivery_reason","LEASE_EXPIRED");
    }

    @Test
    void incidentHttpPageRejectsCustomerOwnerStaffAndBoundsAdministratorPage() throws Exception {
        String path="/api/v1/admin/finance/reconciliation/incidents";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        long buyer=user(slug+"incident-http-buyer@example.invalid","CUSTOMER");
        for (var role : List.of(Map.entry(buyer,"CUSTOMER"),
                Map.entry(owner,"OWNER"),Map.entry(customer,"STAFF"))) {
            mvc.perform(get(path).with(documentUser(role.getKey(),role.getValue())))
                .andExpect(status().isForbidden());
        }
        long admin=user(slug+"incident-http-admin@example.invalid","ADMIN");
        mvc.perform(get(path+"?limit=10").with(documentUser(admin,"ADMIN")))
            .andExpect(status().isOk());
    }

    @Test
    void fullOnlineSettlementReconciliationHonorsRefundDisputeHoldsAndDeduplicates() throws Exception {
        PricingService pricingTarget = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(pricingService);
        boolean previousFullOnline = pricingTarget.fullOnlineEnabled;
        pricingTarget.fullOnlineEnabled = true;
        try {
        prepare();
        db.update("update pricing_policies set payment_mode='FULL_ONLINE' where shop_id=?", shop);
        visits.policy(shop, true);
        login(user(slug + "buyer@example.invalid", "CUSTOMER"));
        var h = request(true);
        visits.hold(h);
        gateway.key = "rzp_test_fixture"; gateway.secret = "fixture"; gateway.hook = "fixture";
        String order = "order_" + shop, pid = "pay_" + shop;
        when(gateway.create(h.id(), 1000)).thenReturn((Map) Map.of("id", order, "amount", 1000, "currency", "INR"));
        visits.action(h.id(), "order", null);
        doReturn(payment("captured", 1000)).when(gateway).fetch(pid);
        payments.verify(h.id(), new VisitPayments.Callback(order, pid, sign((order + "|" + pid).getBytes())));
        db.update("update shop_staff set user_id=? where id=?", customer, staff);
        login(owner);
        String checkinCode = issueCheckinCode(h.id());
        var actions = new VisitActions(new SalonAccess(db), allocator, Clock.fixed(bookingTime(), ZoneOffset.UTC), payments,
                new CancellationPolicyService(db), new FinancialLedger(db), checkinOtp, referrals, offers, salonReferrals);
        new TransactionTemplate(transactions).executeWithoutResult(tx -> actions.apply(h.id(), "checkin", new Visits.Decision("checkin", null, checkinCode), 10));
        for (String action : List.of("start", "finish"))
            new TransactionTemplate(transactions).executeWithoutResult(tx -> actions.apply(h.id(), action, null, 10));
        assertThat(state(h.id())).isEqualTo("DONE");
        long payable = db.queryForObject("select salon_amount_paise from gg_visits where id=?", Long.class, h.id());
        assertThat(payable).isPositive();
        var settlements = new SettlementAdminController(db);
        db.update("insert into visit_refunds(payment,visit,amount,status,reason) values(?,?,100,'REVIEW','test hold')", pid, h.id());
        db.update("delete from settlement_items");
        settlements.reconcile(null);
        assertThat(db.queryForObject("select count(*) from settlement_items where visit=?", Integer.class, h.id())).isZero();
        db.update("update visit_refunds set status='FAILED' where payment=?", pid);
        db.update("insert into payment_disputes(provider_id,payment,visit,amount_paise,currency,status) values(?,?,?,100,'INR','OPEN')",
                "dsp_" + shop, pid, h.id());
        settlements.reconcile(null);
        assertThat(db.queryForObject("select count(*) from settlement_items where visit=?", Integer.class, h.id())).isZero();
        db.update("update payment_disputes set status='CLOSED' where provider_id=?", "dsp_" + shop);
        assertThat(settlements.reconcile(null)).containsEntry("payoutExecutionEnabled", false);
        assertThat(db.queryForObject("select count(*) from settlement_items where visit=?", Integer.class, h.id())).isOne();
        settlements.reconcile(null);
        assertThat(db.queryForObject("select count(*) from settlement_items where visit=?", Integer.class, h.id())).isOne();
        assertThat(db.queryForMap("select amount_paise,status from settlement_items where visit=?", h.id()))
                .containsEntry("amount_paise", payable).containsEntry("status", "ELIGIBLE");
        } finally {
            pricingTarget.fullOnlineEnabled = previousFullOnline;
        }
    }

    @Test
    void disputeWebhookPersistsAndDeduplicatesProviderEvent() throws Exception {
        var h = ordered();
        String pid = "pay_" + shop;
        doReturn(payment("captured", 500)).when(gateway).fetch(pid);
        payments.verify(h.id(), new VisitPayments.Callback("order_" + shop, pid,
            sign(("order_" + shop + "|" + pid).getBytes())));
        var mapper = new tools.jackson.databind.ObjectMapper();
        byte[] raw = mapper.writeValueAsBytes(Map.of("event", "payment.dispute.created", "payload",
            Map.of("dispute", Map.of("entity", Map.of("id", "dsp_" + shop, "payment_id", pid,
                "amount", 500, "currency", "INR", "status", "created")))));
        payments.webhook(raw, sign(raw), "evt_dispute_" + shop);
        assertThat(payments.webhook(raw, sign(raw), "evt_dispute_" + shop)).isEqualTo(Map.of("duplicate", true));
        assertThat(db.queryForObject("select status from payment_disputes where provider_id=?", String.class,
            "dsp_" + shop)).isEqualTo("OPEN");
        assertThat(db.queryForObject("select count(*) from payment_dispute_events where event_id=?", Integer.class,
            "evt_dispute_" + shop)).isOne();
        long admin=user(UUID.randomUUID()+"@example.invalid","ADMIN");
        var jwt=Jwt.withTokenValue("admin").subject(Long.toString(admin)).header("alg","RS256").build();
        var managed=new DisputeAdminController(db).triage("dsp_"+shop,jwt,
            new DisputeAdminController.Triage("Review evidence and prepare provider response",true));
        assertThat(managed).containsEntry("status","ACTION_REQUIRED");
        assertThat(db.queryForMap("select actor_user_id,detail from payment_dispute_events where provider_id=? and actor_user_id is not null","dsp_"+shop))
            .containsEntry("actor_user_id",admin).containsEntry("detail","Review evidence and prepare provider response");
    }

    @Test
    void verifiedPaymentCreatesOneScopedReceiptAcrossRepeatedVerification() throws Exception {
        var hold=ordered();
        long buyer=db.queryForObject("select customer from gg_visits where id=?",Long.class,hold.id());
        String pid="pay_"+shop;
        doReturn(payment("captured",500)).when(gateway).fetch(pid);
        var callback=new VisitPayments.Callback("order_"+shop,pid,
            sign(("order_"+shop+"|"+pid).getBytes()));
        payments.verify(hold.id(),callback);
        payments.verify(hold.id(),callback);
        assertThat(db.queryForObject("""
            select count(*) from booking_inbox where visit=? and recipient=?
              and event='PAYMENT_VERIFIED' and occurrence=?
            """,Integer.class,hold.id(),buyer,pid)).isOne();
        login(buyer);
        assertThat(inbox.page(0).toString()).contains("PAYMENT_VERIFIED","amount_paise=500");
        long foreign=user(UUID.randomUUID()+"@example.invalid","CUSTOMER");
        login(foreign);
        assertThat(inbox.page(0).toString()).doesNotContain(pid,"PAYMENT_VERIFIED");
    }

    @Test
    void refundReviewNoticeCannotClaimProviderCompletion() {
        var hold=ordered();
        long buyer=db.queryForObject("select customer from gg_visits where id=?",Long.class,hold.id());
        db.update("""
            insert into visit_refunds(payment,visit,amount,status,reason)
            values(?, ?, 500, 'QUEUED', 'Synthetic test')
            ""","pay_"+shop,hold.id());
        db.update("update visit_refunds set status='REVIEW' where payment=?","pay_"+shop);
        assertThat(db.queryForObject("""
            select count(*) from booking_inbox where visit=? and recipient=? and event='REFUND_REVIEW'
            """,Integer.class,hold.id(),buyer)).isOne();
        login(buyer);
        assertThat(inbox.page(0).toString()).contains("REFUND_REVIEW").doesNotContain("Refund processed");
        db.update("update visit_refunds set status='PROCESSED',reference=? where payment=?",
            "rfnd_"+shop,"pay_"+shop);
        assertThat(inbox.page(0).toString()).doesNotContain("REFUND_REVIEW").contains("REFUND_PROCESSED");
    }

    @Test
    void settlementDigestSeparatesCompletedAndProcessingAndDeduplicates() {
        var hold=ordered();
        String pid="pay_"+shop;
        db.update("insert into visit_attempts(payment,visit,status,amount) values(?,?,'CAPTURED',500)",pid,hold.id());
        var day=LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1);
        var updated=day.atTime(12,0).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        db.update("""
            insert into settlement_items(visit,payment,amount_paise,idempotency_key,status,updated)
            values(?,?,12500,?,'SETTLED',?)
            """,hold.id(),pid,"digest-test-"+hold.id(),Timestamp.from(updated));
        settlementDigestWorker.generate(day);
        settlementDigestWorker.generate(day);
        assertThat(db.queryForMap("""
            select completed_count,completed_paise,processing_count,processing_paise
            from settlement_digest where shop=? and report_day=?
            """,shop,java.sql.Date.valueOf(day)))
            .containsEntry("completed_count",1L).containsEntry("completed_paise",12500L)
            .containsEntry("processing_count",0L).containsEntry("processing_paise",0L);
        assertThat(db.queryForObject("select count(*) from settlement_digest where shop=? and report_day=?",
            Integer.class,shop,java.sql.Date.valueOf(day))).isOne();
    }

    @Test
    void checkinOtpIsRateLimitedAttemptedAndSingleUse() throws Exception {
        var h=ordered();
        String pid="pay_"+shop;
        doReturn(payment("captured",500)).when(gateway).fetch(pid);
        payments.verify(h.id(),new VisitPayments.Callback("order_"+shop,pid,
            sign(("order_"+shop+"|"+pid).getBytes())));
        String correct=issueCheckinCode(h.id());
        String wrong=correct.equals("000000") ? "000001" : "000000";
        var actions=new VisitActions(new SalonAccess(db),allocator,Clock.fixed(bookingTime(),ZoneOffset.UTC),payments,
            new CancellationPolicyService(db),new FinancialLedger(db),checkinOtp,referrals,offers,salonReferrals);
        assertThatThrownBy(()->actions.apply(h.id(),"checkin",new Visits.Decision("checkin",null,wrong),10))
            .isInstanceOf(RuntimeException.class);
        assertThat(db.queryForObject("select attempts from visit_checkin_otps where visit=?",Integer.class,h.id())).isEqualTo(1);
        actions.apply(h.id(),"checkin",new Visits.Decision("checkin",null,correct),10);
        assertThat(state(h.id())).isEqualTo("CHECKED_IN");
        assertThatThrownBy(()->actions.apply(h.id(),"checkin",new Visits.Decision("checkin",null,correct),10))
            .isInstanceOf(RuntimeException.class);
    }

    @Test
    void introductoryWaiversAreSnapshottedAndZeroAdvanceSkipsGatewayOrder() {
        prepare();
        visits.policy(shop,true);
        db.update("update shops set introduction_started_at=now() where id=?",shop);
        db.update("update pricing_policies set customer_fee_paise=300 where shop_id=?",shop);
        long buyer=user(UUID.randomUUID()+"@example.invalid","CUSTOMER");
        login(buyer);
        var first=visits.quote(new Allocation.Pick(shop,0,0,List.of(sid),Allocation.Mode.AUTO,bookingTime()));
        assertThat(first.pricing().customerFeePaise()).isZero();
        assertThat(first.pricing().commissionPaise()).isZero();
        var firstHold=new Visits.Hold(UUID.randomUUID(),first.pick(),first.price(),first.release(),true,"",first.token(),first.additional());
        visits.hold(firstHold);
        assertThat(state(firstHold.id())).isEqualTo("CONFIRMED");
        assertThat(db.queryForMap("select pricing_customer_fee_waived,pricing_salon_commission_waived,token from gg_visits where id=?",firstHold.id()))
            .containsEntry("pricing_customer_fee_waived",true).containsEntry("pricing_salon_commission_waived",true).containsEntry("token",0);
        var second=visits.quote(new Allocation.Pick(shop,0,0,List.of(sid),Allocation.Mode.AUTO,bookingTime().plusSeconds(7200)));
        assertThat(second.pricing().customerFeePaise()).isEqualTo(300);
        assertThat(second.pricing().commissionPaise()).isZero();
        var secondHold=new Visits.Hold(UUID.randomUUID(),second.pick(),second.price(),second.release(),true,"",second.token(),second.additional());
        visits.hold(secondHold);
        assertThat(db.queryForMap("select pricing_customer_fee_waived,pricing_salon_commission_waived,token from gg_visits where id=?",secondHold.id()))
            .containsEntry("pricing_customer_fee_waived",false).containsEntry("pricing_salon_commission_waived",true).containsEntry("token",300);
        verify(gateway,never()).create(any(),anyInt());
    }

    @Test
    void customerReferralCodesLinkOnlyCustomerRegistrationsAndDoNotInventRewardValues() {
        long referrer=user(UUID.randomUUID()+"@example.invalid","CUSTOMER");
        login(referrer);
        var created=referrals.mine();
        String code=(String)created.get("code");
        assertThat(code).startsWith("GG");
        assertThat(created.get("rewardConfigured")).isEqualTo(false);
        assertThat(created.get("rewardAmountPaise")).isNull();
        assertThatThrownBy(()->referrals.validateForRegistration(code,"OWNER")).isInstanceOf(RuntimeException.class);
        long invitee=user(UUID.randomUUID()+"@example.invalid","CUSTOMER");
        referrals.validateForRegistration(code,"CUSTOMER");
        referrals.attach(invitee,code);
        assertThat(db.queryForMap("select referrer,invitee,status from customer_referrals where invitee=?",invitee))
            .containsEntry("referrer",referrer).containsEntry("invitee",invitee).containsEntry("status","REGISTERED");
        assertThatThrownBy(()->referrals.attach(referrer,code)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void campaignReservationsAreAtomicAndReleasedUsesCanRetry() {
        prepare();
        long admin=user(UUID.randomUUID()+"@example.invalid","ADMIN");
        long buyer=user(UUID.randomUUID()+"@example.invalid","CUSTOMER");
        var campaign=offers.create(new OfferCampaigns.NewCampaign("SAVEFEE","Fee waiver","CUSTOMER_FEE_WAIVER",300,
            Instant.now().minusSeconds(60),Instant.now().plusSeconds(3600),2,"ACTIVE"),admin);
        long campaignId=((Number)campaign.get("id")).longValue();
        var base=PricingEngine.calculate(new PricingEngine.Policy(1,shop,1,PricingEngine.Model.CUSTOMER_PLUS_COMMISSION,PricingEngine.PaymentMode.SPLIT,300,300,400,600,5000,0),new BigDecimal("100.00"),false);
        var applied=offers.quote("SAVEFEE",buyer,base);
        assertThat(applied.savingsPaise()).isEqualTo(300);
        UUID one=UUID.randomUUID(),two=UUID.randomUUID();
        db.update("insert into gg_visits(id,shop,customer,staff,chair,service,starts,finishes,released,price,token,notes,state,source,method,deadline) values(?,?,?,?,?,?,now()+interval '2 hours',now()+interval '3 hours',now()+interval '3 hours',100,0,'','REQUESTED','ONLINE','AUTO',now()+interval '30 minutes'),(?,?,?,?,?,?,now()+interval '4 hours',now()+interval '5 hours',now()+interval '5 hours',100,0,'','REQUESTED','ONLINE','AUTO',now()+interval '30 minutes')",
            one,shop,buyer,staff,cid,sid,two,shop,user(UUID.randomUUID()+"@example.invalid","CUSTOMER"),staff,cid,sid);
        offers.reserve(campaignId,buyer,one,300);
        assertThatThrownBy(()->offers.reserve(campaignId,buyer,two,300)).isInstanceOf(RuntimeException.class);
        offers.release(one);
        offers.reserve(campaignId,buyer,two,300);
        assertThat(db.queryForObject("select reserved_paise from offer_campaigns where id=?",Long.class,campaignId)).isEqualTo(300);
    }

    @Test
    void salonFundedOffersPreservePlatformRevenueAndEnforceEligibilityAndBudget() {
        prepare();
        var salonOffers=new SalonOffers(db);
        long owner=user(UUID.randomUUID()+"@example.invalid","OWNER");
        long buyer=user(UUID.randomUUID()+"@example.invalid","CUSTOMER");
        Instant monday=LocalDate.of(2026,12,28).atTime(10,0).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        Instant from=Instant.now().minusSeconds(3600),until=Instant.now().plusSeconds(86400);
        var split=PricingEngine.calculate(new PricingEngine.Policy(1,shop,1,PricingEngine.Model.CUSTOMER_PLUS_COMMISSION,
            PricingEngine.PaymentMode.SPLIT,300,300,400,600,5000,0),new BigDecimal("100.00"),false);
        var full=PricingEngine.calculate(new PricingEngine.Policy(1,shop,1,PricingEngine.Model.CUSTOMER_PLUS_COMMISSION,
            PricingEngine.PaymentMode.FULL_ONLINE,300,300,400,600,5000,0),new BigDecimal("100.00"),false);
        String[] kinds={"PERCENT","FIXED","COMBO","FIRST_VISIT","DAY_SPECIFIC","OFF_PEAK"};
        for(int i=0;i<kinds.length;i++) {
            var created=salonOffers.create(shop,owner,new SalonOffers.NewOffer("SALON"+i,"Salon offer "+i,kinds[i],
                i==0?1000:0,i==0?0:1000,i==2?List.of(sid, sid+1):List.of(),i==4?1:null,
                i==5?540:null,i==5?660:null,0,1000,1,from,until));
            long id=((Number)created.get("id")).longValue();
            db.update("update salon_offers set status='ACTIVE',approved_by=? where id=?",owner,id);
            var applied=salonOffers.quote("SALON"+i,shop,buyer,i==2?List.of(sid,sid+1):List.of(sid),monday,
                i==0?split:full);
            assertThat(applied.savingsPaise()).isEqualTo(1000);
            assertThat(applied.pricing().platformRevenuePaise()).isEqualTo(700);
            assertThat(applied.pricing().salonAmountPaise()).isEqualTo(8600);
            assertThat(applied.pricing().customerTotalPaise()).isEqualTo(9300);
            assertThat(applied.pricing().platformChargePaise()).isEqualTo(i==0?700:9300);
            if(i==0) {
                UUID visit=UUID.randomUUID();
                db.update("insert into gg_visits(id,shop,customer,staff,chair,service,starts,finishes,released,price,token,notes,state,source,method,deadline) values(?,?,?,?,?,?,now()+interval '2 hours',now()+interval '3 hours',now()+interval '3 hours',100,0,'','REQUESTED','ONLINE','AUTO',now()+interval '30 minutes')",visit,shop,buyer,staff,cid,sid);
                salonOffers.reserve(id,buyer,visit,1000);
                assertThatThrownBy(()->salonOffers.quote("SALON0",shop,buyer,List.of(sid),monday,split)).isInstanceOf(RuntimeException.class);
                salonOffers.release(visit);
                assertThat(db.queryForObject("select reserved_paise from salon_offers where id=?",Long.class,id)).isZero();
            }
        }
    }

    @Test
    void salonDiscountIsSnapshottedOnHeldBookingAndFundedFromSalonBalance() {
        prepare();
        long admin=user(UUID.randomUUID()+"@example.invalid","ADMIN");
        long buyer=user(UUID.randomUUID()+"@example.invalid","CUSTOMER");
        var salonOffers=new SalonOffers(db);
        var created=salonOffers.create(shop,owner,new SalonOffers.NewOffer("TRIMLESS","Trim discount","FIXED",0,500,
            List.of(),null,null,null,0,500,1,Instant.now().minusSeconds(60),Instant.now().plusSeconds(3600)));
        long offerId=((Number)created.get("id")).longValue();
        db.update("update salon_offers set status='ACTIVE',approved_by=? where id=?",admin,offerId);
        login(buyer);
        var quote=visits.quote(new Allocation.Pick(shop,0,0,List.of(sid),Allocation.Mode.AUTO,bookingTime(),null,"TRIMLESS"));
        assertThat(quote.salonOfferId()).isEqualTo(offerId);
        assertThat(quote.salonOfferSavingsPaise()).isEqualTo(500);
        assertThat(quote.pricing().customerTotalPaise()).isEqualTo(quote.pricing().serviceAmountPaise()+quote.pricing().customerFeePaise());
        assertThat(quote.pricing().platformChargePaise()+quote.pricing().salonAmountPaise()).isEqualTo(quote.pricing().customerTotalPaise());
        var hold=new Visits.Hold(UUID.randomUUID(),quote.pick(),quote.price(),quote.release(),false,"",quote.token(),quote.additional());
        visits.hold(hold);
        var saved=db.queryForMap("select salon_offer_id,salon_offer_savings_paise,service_amount_paise,customer_total_paise,salon_amount_paise,platform_charge_paise,pricing_locked from gg_visits where id=?",hold.id());
        assertThat(saved).containsEntry("salon_offer_id",offerId).containsEntry("salon_offer_savings_paise",500L).containsEntry("pricing_locked",true);
        assertThat(((Number)saved.get("customer_total_paise")).longValue())
            .isEqualTo(((Number)saved.get("platform_charge_paise")).longValue()+((Number)saved.get("salon_amount_paise")).longValue());
        assertThat(db.queryForObject("select reserved_paise from salon_offers where id=?",Long.class,offerId)).isEqualTo(500);
    }

    @Test
    void salonReferralEligibilityCountsOnlyCapturedCompletedBookings() {
        long referrerOwner=user(UUID.randomUUID()+"@example.invalid","OWNER");
        login(referrerOwner);
        long referrerShop=db.queryForObject("insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Referral Studio',?,'GENTS','ACTIVE') returning id",Long.class,referrerOwner,UUID.randomUUID().toString());
        var details=salonReferrals.mine(referrerShop);
        String code=(String)details.get("code");
        assertThat(code).startsWith("GS");
        long referredOwner=user(UUID.randomUUID()+"@example.invalid","OWNER");
        long referredShop=db.queryForObject("insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Referred Studio',?,'GENTS','ACTIVE') returning id",Long.class,referredOwner,UUID.randomUUID().toString());
        salonReferrals.attach(referredShop,code);
        assertThat(db.queryForObject("select genuine_completed_bookings from salon_referrals where referred_shop=?",Integer.class,referredShop)).isZero();
    }

    @Test
    void cancellationAndMove() throws Exception {
        var h = ordered();
        String pid = "pay_" + shop;
        doReturn(payment("captured", 500)).when(gateway).fetch(pid);
        payments.verify(
            h.id(),
            new VisitPayments.Callback("order_" + shop, pid, sign(("order_" + shop + "|" + pid).getBytes()))
        );
        assertThatThrownBy(() ->
            visits.action(
                h.id(),
                "reschedule",
                new Visits.Decision("break", bookingTime().plusSeconds(10800))
            )
        ).isInstanceOf(RuntimeException.class);
        visits.action(h.id(), "reschedule", new Visits.Decision("move", bookingTime().plusSeconds(3600)));
        visits.action(h.id(), "cancel", null);
        assertThat(
            db.queryForObject("select status from visit_refunds where payment=?", String.class, pid)
        ).isEqualTo("QUEUED");
    }

    @Test
    void lateCapture() throws Exception {
        var h = ordered();
        db.update("update gg_visits set deadline=now()-interval '1 minute' where id=?", h.id());
        doReturn(List.of(payment("captured", 500)))
            .when(gateway)
            .payments("order_" + shop);
        visits.action(h.id(), "sync", null);
        assertThat(state(h.id())).isEqualTo("EXPIRED");
        assertThat(db.queryForObject("select count(*) from review_receipts where visit=?",Integer.class,h.id())).isZero();
        assertThat(
            db.queryForObject("select count(*) from visit_refunds where visit=?", Integer.class, h.id())
        ).isOne();
    }

    @Test
    void expiryAndPaymentVerificationLeaveOneLateRefund() throws Exception {
        var hold = ordered();
        long buyer = db.queryForObject("select customer from gg_visits where id=?", Long.class, hold.id());
        String paymentId = "pay_" + shop, order = "order_" + shop;
        db.update("update gg_visits set deadline=now()-interval '1 minute' where id=?", hold.id());
        doReturn(payment("captured", 500)).when(gateway).fetch(paymentId);
        var callback = new VisitPayments.Callback(order, paymentId,
            sign((order + "|" + paymentId).getBytes()));
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var expiry = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                new VisitExpiry(new SalonAccess(db)).release();
                return true;
            });
            var verification = pool.submit(() -> {
                login(buyer);
                try {
                    start.await(10, TimeUnit.SECONDS);
                    return payments.verify(hold.id(), callback);
                } finally { clear(); }
            });
            assertThat(expiry.get(20, TimeUnit.SECONDS)).isTrue();
            assertThat(verification.get(20, TimeUnit.SECONDS)).isEqualTo(Map.of("received", false));
        }
        assertThat(state(hold.id())).isEqualTo("EXPIRED");
        assertThat(db.queryForObject("select count(*) from visit_refunds where payment=?", Integer.class,
            paymentId)).isOne();
        assertThat(db.queryForObject("select count(*) from financial_journals where event_key=?", Integer.class,
            "capture:" + paymentId)).isOne();
    }

    @Test
    void customerLateCancellationUsesConfiguredDeduction() throws Exception {
        var h = ordered();
        String pid = "pay_" + shop;
        doReturn(payment("captured", 500)).when(gateway).fetch(pid);
        payments.verify(h.id(), new VisitPayments.Callback("order_" + shop, pid,
            sign(("order_" + shop + "|" + pid).getBytes())));
        cancellationPolicies.update(shop, 120, 200, owner, "Test late cancellation deduction");
        db.update("update gg_visits set starts=now()+interval '30 minutes' where id=?", h.id());
        visits.action(h.id(), "cancel", null);
        assertThat(db.queryForObject("select amount from visit_refunds where payment=?", Integer.class, pid)).isEqualTo(300);
        assertThat(db.queryForObject("select refund_basis from visit_refunds where payment=?", String.class, pid)).isEqualTo("CANCELLATION");
    }

    @Test
    void noShowRefundsCommissionAmountOnly() throws Exception {
        var h = ordered();
        String pid = "pay_" + shop;
        doReturn(payment("captured", 500)).when(gateway).fetch(pid);
        payments.verify(h.id(), new VisitPayments.Callback("order_" + shop, pid,
            sign(("order_" + shop + "|" + pid).getBytes())));
        db.update("update gg_visits set starts=now()-interval '11 minutes' where id=?", h.id());
        login(owner);
        visits.action(h.id(), "noshow", null);
        assertThat(db.queryForObject("select amount from visit_refunds where payment=?", Integer.class, pid)).isEqualTo(500);
        assertThat(db.queryForObject("select refund_basis from visit_refunds where payment=?", String.class, pid)).isEqualTo("NO_SHOW_COMMISSION");
    }

    @Test
    void activeServiceHasStaffAndChairOccupancyGuards() {
        assertThat(db.queryForObject("""
            select count(*) from pg_indexes where schemaname=current_schema()
              and indexname in ('one_active_service_per_staff','one_active_service_per_chair')
            """, Integer.class)).isEqualTo(2);
    }

    @Test
    void groupRollback() {
        prepare();
        login(user(slug + "buyer@example.invalid", "CUSTOMER"));
        var h = request(false);
        var guests = List.of(new Visits.Guest("Friend", List.of(sid)));
        assertThatThrownBy(() -> visits.group(new Visits.Group(h, guests, true, null))).isInstanceOf(
            RuntimeException.class
        );
        assertThat(
            db.queryForObject("select count(*) from gg_visits where shop=?", Integer.class, shop)
        ).isZero();
        var preview = (Map<?, ?>) visits.group(new Visits.Group(h, guests, false, null));
        visits.group(new Visits.Group(h, guests, false, (String) preview.get("signature")));
        assertThat(
            db.queryForObject("select count(*) from gg_visits where shop=?", Integer.class, shop)
        ).isEqualTo(2);
        login(owner);
        visits.action(h.id(), "decline", new Visits.Decision("Closed", null));
        assertThat(
            db.queryForObject(
                "select count(*) from gg_visits where shop=? and state='DECLINED'",
                Integer.class,
                shop
            )
        ).isEqualTo(2);
    }

    @Test
    void groupAndWalkPoliciesBothEnabled() {
        independentBookingPolicies(true, true);
    }

    @Test
    void groupEnabledWhileWalkDisabled() {
        independentBookingPolicies(false, true);
    }

    @Test
    void walkEnabledWhileGroupDisabled() {
        independentBookingPolicies(true, false);
    }

    @Test
    void groupAndWalkPoliciesBothDisabled() {
        independentBookingPolicies(false, false);
    }

    private void setBookingFlags(boolean walk, boolean group) {
        var policy = policyService.getPolicy(owner, shop);
        policyService.putPolicy(owner, shop, new com.gullygroom.shop.ShopDtos.PolicyRequest(
            20, 14, 0, 0, 10, walk, true, true, group, policy.revision(), 15, true
        ));
    }

    private void assertBookingRows(UUID id, int expected) {
        assertThat(db.queryForObject(
            "select count(*) from gg_visits where id=? or group_id=?", Integer.class, id, id
        )).isEqualTo(expected);
    }

    private void independentBookingPolicies(boolean walkEnabled, boolean groupEnabled) {
        prepare();
        // Obtain a valid group quote first, also when the final policy will disable groups.
        // A stale but otherwise valid signature must not bypass the current policy.
        setBookingFlags(walkEnabled, true);
        long buyer = user(slug + "policy-group@example.invalid", "CUSTOMER");
        login(buyer);
        var primary = request(false);
        var guests = List.of(new Visits.Guest("Friend", List.of(sid)));
        var previewRequest = new Visits.Group(primary, guests, false, null);
        var preview = (Map<?, ?>) visits.group(previewRequest);
        assertBookingRows(primary.id(), 0);
        var guest = (CustomerQuote) ((List<?>) preview.get("guests")).getFirst();
        assertThat(guest.token()).isZero();
        assertThat(primary.token()).isEqualTo(500);
        assertThat((BigDecimal) preview.get("total"))
            .isEqualByComparingTo(primary.price().add(guest.price()));
        var finalRequest = new Visits.Group(primary, guests, false, (String) preview.get("signature"));

        login(owner);
        if (!groupEnabled) setBookingFlags(walkEnabled, false);
        var walk = new Visits.Walk(UUID.randomUUID(), new Allocation.Pick(
            shop, staff, cid, List.of(sid), Allocation.Mode.SPECIFIC, bookingTime().plusSeconds(5 * 3600)
        ), "Walk-in guest", null, "CASH", false);

        if (walkEnabled) {
            assertThat((List<?>) visits.walkMenu(shop)).isNotEmpty();
            visits.walk(walk);
            assertThat(state(walk.id())).isEqualTo("CONFIRMED");
            assertThat(visits.walk(walk)).isEqualTo(Map.of("id", walk.id()));
        } else {
            assertThat((List<?>) visits.walkMenu(shop)).isEmpty();
            assertThatThrownBy(() -> visits.walk(walk)).isInstanceOf(ConflictException.class);
            var offline = new Visits.Walk(UUID.randomUUID(), walk.pick(), walk.name(), null, "CASH", true);
            assertThatThrownBy(() -> visits.walk(offline)).isInstanceOf(ConflictException.class);
            assertBookingRows(walk.id(), 0);
            assertBookingRows(offline.id(), 0);
        }

        login(buyer);
        if (!groupEnabled) {
            assertThatThrownBy(() -> visits.group(previewRequest)).isInstanceOf(ConflictException.class);
            assertBookingRows(primary.id(), 0);
            assertThatThrownBy(() -> visits.group(finalRequest)).isInstanceOf(ConflictException.class);
            assertBookingRows(primary.id(), 0);
            // Single-customer online bookings remain available when groups are disabled.
            assertThat(visits.hold(primary)).isEqualTo(Map.of("id", primary.id()));
            assertBookingRows(primary.id(), 1);
            return;
        }

        // This fixture has one chair and one barber: a parallel guest cannot be allocated.
        assertThatThrownBy(() -> visits.group(new Visits.Group(primary, guests, true, null)))
            .isInstanceOf(ConflictException.class);
        assertBookingRows(primary.id(), 0);
        assertThat(visits.group(finalRequest)).isEqualTo(Map.of("id", primary.id()));
        assertBookingRows(primary.id(), 2);
        assertThat(visits.group(finalRequest)).isEqualTo(Map.of("id", primary.id()));
        assertBookingRows(primary.id(), 2);
        assertThat(db.queryForObject(
            "select token from gg_visits where group_id=?", Integer.class, primary.id()
        )).isZero();

        // Existing successful, identical requests must still resolve after a policy change.
        login(owner);
        setBookingFlags(false, false);
        if (walkEnabled) assertThat(visits.walk(walk)).isEqualTo(Map.of("id", walk.id()));
        login(buyer);
        assertThat(visits.group(finalRequest)).isEqualTo(Map.of("id", primary.id()));
        assertBookingRows(primary.id(), 2);
    }

    @Test
    void rcClockBoundaries() {
        prepare();
        var clockStart=bookingTime();
        var tx=new TransactionTemplate(transactions);
        var pick=new Allocation.Pick(shop,staff,cid,List.of(sid),Allocation.Mode.SPECIFIC,clockStart);
        var id=UUID.randomUUID();
        visits.walk(new Visits.Walk(id,pick,"Boundary",null,"CASH",false));
        for(String action:List.of("checkin","stop","noshow")) {
            long edge=switch(action){case "checkin" -> -1800; case "stop" -> 0; default -> 600;};
            for(int delta:List.of(-1,0,1)) {
                var server=Clock.fixed(clockStart.plusSeconds(edge).plusMillis(delta),ZoneOffset.UTC);
                var actions=new VisitActions(new SalonAccess(db),allocator,server,payments,new CancellationPolicyService(db),new FinancialLedger(db),checkinOtp,referrals,offers,salonReferrals);
                String otp=action.equals("checkin") && db.queryForObject("select customer is not null from gg_visits where id=?",Boolean.class,id) ? issueCheckinCode(id) : null;
                tx.executeWithoutResult(status->{
                    status.setRollbackOnly();
                    var decision=action.equals("checkin") ? new Visits.Decision("checkin",null,otp) : null;
                    if(action.equals("stop") ? delta<0 : delta>=0) actions.apply(id,action,decision,10);
                    else assertThatThrownBy(()->actions.apply(id,action,decision,10)).isInstanceOf(GullyGroomException.class);
                });
                assertThat(state(id)).isEqualTo("CONFIRMED");
            }
        }
        var rules=policyService.getPolicy(owner,shop);
        assertThatThrownBy(()->policyService.putPolicy(owner,shop,new com.gullygroom.shop.ShopDtos.PolicyRequest(
                30,14,0,0,15,true,true,true,true,rules.revision(),15,true))).isInstanceOf(ConflictException.class);
        assertThat(state(id)).isEqualTo("CONFIRMED");
    }

    @Autowired com.gullygroom.user.UserService users;
    @Autowired com.gullygroom.user.UserAccountRepository accounts;

    @Test
    void rcAdministratorRace() throws Exception {
        long a=user(slug+"a@example.invalid","ADMIN"), b=user(slug+"b@example.invalid","ADMIN");
        long target=user(slug+"target@example.invalid","CUSTOMER");
        var barrier=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)){
            var calls=new ArrayList<Future<Boolean>>();
            for(long actor:List.of(a,b)) calls.add(pool.submit(()->{
                login(actor);
                var jwt=(Jwt)SecurityContextHolder.getContext().getAuthentication().getPrincipal();
                SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,List.of(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))));
                var req=new org.springframework.mock.web.MockHttpServletRequest();
                var next=actor==a?com.gullygroom.user.AccountStatus.SUSPENDED:com.gullygroom.user.AccountStatus.BANNED;
                try {
                    for(long protectedId:List.of(a,b)) assertThatThrownBy(()->users.updateAccountStatus(actor,protectedId,next,"blocked",req))
                        .isInstanceOf(BusinessRuleException.class);
                    new TransactionTemplate(transactions).executeWithoutResult(status->{
                        accounts.findById(target).orElseThrow();
                        try {barrier.await(10,TimeUnit.SECONDS);} catch(Exception e){throw new IllegalStateException(e);}
                        users.updateAccountStatus(actor,target,next,"race",req);
                    });
                    return true;
                } catch(org.springframework.dao.OptimisticLockingFailureException stale){return false;}
                finally{clear();}
            }));
            boolean first=calls.getFirst().get(20,TimeUnit.SECONDS);
            assertThat(calls.getLast().get(20,TimeUnit.SECONDS)).isNotEqualTo(first);
            String expected=first?"SUSPENDED":"BANNED";
            assertThat(db.queryForObject("select account_status from users where id=?",String.class,target)).isEqualTo(expected);
            assertThat(db.queryForList("select detail from auth_audit_events where event_type='ADMIN_STATUS_CHANGE' and outcome='SUCCESS' and user_id in (?,?,?)",String.class,target,a,b))
                .containsExactly("By="+(first?a:b)+", Status="+expected+", Reason=race");
        }
    }

    @Test
    void reconcilesPolicyOnlyWithOwnerRevision() throws Exception {
        prepare();
        var initial = policyService.getPolicy(owner, shop);
        assertThat(initial.minAdvanceMinutes()).isEqualTo(20);
        assertThat(initial.maxAdvanceDays()).isEqualTo(14);
        assertThat(initial.cleanupBufferMinutes()).isZero();
        assertThat(initial.revision()).isZero();
        db.update("insert into shop_policies(shop_id,min_advance_minutes) values(?,71)",shop);
        assertThat(policyService.getPolicy(owner,shop).legacy()).contains("71 min");
        assertThatThrownBy(()->policyService.putPolicy(owner,shop,new com.gullygroom.shop.ShopDtos.PolicyRequest(
                30,14,0,0,10,true,true,true,true,0L,15,false))).isInstanceOf(ConflictException.class);
        var change = new com.gullygroom.shop.ShopDtos.PolicyRequest(
                45, 21, 0, 7, 10, false, true, true, false, initial.revision(), 15, true);
        assertThatThrownBy(() -> policyService.putPolicy(customer, shop, change)).isInstanceOf(RuntimeException.class);
        assertThat(race(owner, () -> policyService.putPolicy(owner, shop, change))).isOne();
        assertThat(policyService.getPolicy(owner,shop).revision()).isEqualTo(1L);
        assertThat(policyService.getPolicy(owner, shop).minAdvanceMinutes()).isEqualTo(45);
        assertThatThrownBy(() -> policyService.putPolicy(owner, shop, change)).isInstanceOf(RuntimeException.class);
        assertThat(visits.walkMenu(shop).toString()).isEqualTo("[]");
        login(user(slug + "policybuyer@example.org", "CUSTOMER"));
        var quote = visits.quote(new Allocation.Pick(shop,staff,cid,List.of(sid),
                Allocation.Mode.SPECIFIC,bookingTime()));
        assertThat(quote.release()).isEqualTo(quote.completion().plusSeconds(7*60));
        assertThatThrownBy(() -> visits.quote(new Allocation.Pick(shop, staff, cid, List.of(sid),
                Allocation.Mode.SPECIFIC, bookingTime().plusSeconds(28*86400L)))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> visits.quote(new Allocation.Pick(shop, staff, cid, List.of(sid),
                Allocation.Mode.SPECIFIC, Instant.now().plusSeconds(60)))).isInstanceOf(RuntimeException.class);
    }

    @Autowired
    com.gullygroom.shop.ShopOwnerService policyService;

    @Test
    void historyBeyondThreeHundredIsScopedAndStable() {
        prepare();
        db.update("""
            insert into gg_visits(id,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,deadline,source)
            select gen_random_uuid(),?,?,?,?,now()-interval '3 hours',now()-interval '2 hours',
                now()-interval '1 hour',100,0,'','CANCELLED',now(),'WALK_IN' from generate_series(1,301)
            """,shop,staff,cid,sid);
        var last = (Map<?, ?>) visits.list(true,false,null,6,"","CANCELLED",null);
        var rows = (List<?>) last.get("rows");
        assertThat(rows.size()).isOne();
        String ref = ((Map<?, ?>) rows.getFirst()).get("id").toString();
        assertThat(visits.list(true,false,null,6,"","CANCELLED",null).toString()).contains(ref);
        assertThat(visits.list(true,false,null,0,ref,"CANCELLED",null).toString()).contains(ref);
        login(user(slug+"other@example.org","OWNER"));
        assertThat(visits.list(true,false,null,0,ref,"",null).toString()).doesNotContain(ref);
    }

    @Test
    void holidayRevisionsAreScopedAndProtectReservations() {
        prepare();
        var date=bookingTime().atZone(ZoneId.of("Asia/Kolkata")).toLocalDate();
        var request=new com.gullygroom.shop.ShopDtos.HolidayRequest(date,date,true,null,null,"Closed",null);
        var created=policyService.createHoliday(owner,shop,request);
        var current=policyService.listHolidays(owner,shop).getFirst();
        assertThatThrownBy(()->policyService.deleteHoliday(customer,shop,created.id(),current.revision())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->policyService.updateHoliday(owner,shop,created.id(),request)).isInstanceOf(RuntimeException.class);
        policyService.updateHoliday(owner,shop,created.id(),new com.gullygroom.shop.ShopDtos.HolidayRequest(
                date,date,true,null,null,"Updated reason",current.revision()));
        assertThatThrownBy(()->policyService.deleteHoliday(owner,shop,created.id(),current.revision())).isInstanceOf(RuntimeException.class);
        policyService.deleteHoliday(owner,shop,created.id(),policyService.listHolidays(owner,shop).getFirst().revision());
        visits.walk(new Visits.Walk(UUID.randomUUID(),new Allocation.Pick(shop,staff,cid,List.of(sid),
                Allocation.Mode.SPECIFIC,bookingTime()),"Guest",null,"CASH",false));
        assertThatThrownBy(()->policyService.createHoliday(owner,shop,request)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void selectionModesWithCompetingBarbers() {
        prepare();
        long faster=db.queryForObject("""
            insert into shop_staff(shop_id,user_id,display_name,level,bookable)
            values(?,?,'Fast','SENIOR',true) returning id
            """, Long.class,shop,customer);
        assignments.assign(shop,faster,sid,new AssignmentService.Link(null,15,true,null));
        calendar.replace(shop,faster,new ScheduleService.Week(0L,List.of(w("SHIFT",9,18))));
        visits.walk(new Visits.Walk(UUID.randomUUID(),new Allocation.Pick(shop,staff,cid,List.of(sid),
                Allocation.Mode.SPECIFIC,bookingTime().plusSeconds(7200)),"Guest",null,"CASH",false));
        login(user(slug+"buyer@example.invalid","CUSTOMER"));
        for (var mode : Allocation.Mode.values()) {
            var q=visits.quote(new Allocation.Pick(shop,mode==Allocation.Mode.SPECIFIC?staff:0,
                    cid,List.of(sid),mode,bookingTime()));
            assertThat(q.pick().staff()).as(mode.name()).isEqualTo(
                    mode==Allocation.Mode.FASTEST || mode==Allocation.Mode.AUTO?faster:staff);
        }
    }

    @Test
    void offlineWalk() {
        prepare();
        var pick = new Allocation.Pick(
            shop,
            staff,
            cid,
            List.of(sid),
            Allocation.Mode.SPECIFIC,
            bookingTime()
        );
        var w = new Visits.Walk(UUID.randomUUID(), pick, "Guest", null, "CASH", true);
        visits.walk(w);
        visits.walk(w);
        assertThat(visits.list(true, false, null, 0, w.id().toString(), "", null).toString()).contains(w.id().toString());
        assertThat(visits.list(true, false, null, 1, w.id().toString(), "", null).toString()).doesNotContain(w.id().toString());

        assertThat(state(w.id())).isEqualTo("CONFIRMED");
        assertThatThrownBy(() ->
            visits.walk(new Visits.Walk(UUID.randomUUID(), pick, "Second", null, "CASH", false))
        ).isInstanceOf(RuntimeException.class);
        visits.action(w.id(), "delay", new Visits.Decision("delay", bookingTime().plusSeconds(3600)));
        assertThat(
            db.queryForObject("select count(*) from gg_visits where shop=?", Integer.class, shop)
        ).isOne();
    }

    @Test
    void delayedPreviousDayVisitBlocksSlotsUntilCleanupEnds() {
        prepare();
        db.update(
            """
            update shop_business_intervals set start_time='00:00'
            where business_hour_id in (select id from shop_business_hours where shop_id=? and day_of_week=1)
            """,
            shop
        );
        db.update(
            """
            update staff_windows set starts='00:00'
            where shop_id=? and staff_id=? and weekday=1 and work_date is null and kind='SHIFT'
            """,
            shop,
            staff
        );

        var zone = ZoneId.of("Asia/Kolkata");
        var date = bookingTime().atZone(zone).toLocalDate();
        var midnight = date.atStartOfDay(zone).toInstant();
        var id = UUID.randomUUID();
        // The scheduled release is 23:15, but the delayed finish is 00:25 plus five minutes of cleanup.
        db.update(
            """
            insert into gg_visits(id,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,deadline,source)
            values(?,?,?,?,?,?,?,?,20,0,'','CONFIRMED',?,'WALK_IN')
            """,
            id,
            shop,
            staff,
            cid,
            sid,
            Timestamp.from(midnight.minusSeconds(4200)),
            Timestamp.from(midnight.minusSeconds(3000)),
            Timestamp.from(midnight.minusSeconds(2700)),
            Timestamp.from(midnight)
        );
        visits.action(id, "delay", new Visits.Decision("Delay", midnight.plusSeconds(1500)));
        var pick = new Allocation.Pick(shop, staff, cid, List.of(sid), Allocation.Mode.SPECIFIC, null);
        var slots = allocator.find(pick, date, 0, null, true);
        assertThat(slots)
            .extracting(q -> q.pick().start())
            .doesNotContain(midnight, midnight.plusSeconds(900))
            .contains(midnight.plusSeconds(1800));
    }

    @Test
    void notificationTimeline() {
        prepare();
        login(user(slug + "buyer@example.invalid", "CUSTOMER"));
        var h = request(false);
        visits.hold(h);
        assertThat(visits.list(false, false).toString()).contains("REQUESTED", "timeline");
        login(owner);
        visits.action(h.id(), "decline", new Visits.Decision("closed", null));
        assertThat(
            db.queryForList(
                "select event from visit_notifications where visit=? order by id",
                String.class,
                h.id()
            )
        ).containsExactly("REQUESTED", "DECLINED");
    }

    boolean tryHold(long buyer, Visits.Hold h, CyclicBarrier barrier) throws Exception {
        login(buyer);
        try {
            barrier.await(10, TimeUnit.SECONDS);
            visits.hold(h);
            return true;
        } catch (com.gullygroom.common.exception.ConflictException e) {
            return false;
        } finally {
            clear();
        }
    }

    boolean raceAction(long actor, UUID visit, String action, Visits.Decision decision,
                       CyclicBarrier barrier) throws Exception {
        login(actor);
        try {
            barrier.await(10, TimeUnit.SECONDS);
            visits.action(visit, action, decision);
            return true;
        } catch (ConflictException rejected) {
            return false;
        } finally {
            clear();
        }
    }

    @Test
    void ownerConfirmationAndCustomerCancellationSerialize() throws Exception {
        prepare();
        long buyer = user(slug + "-race-buyer@example.invalid", "CUSTOMER");
        login(buyer);
        var hold = request(false);
        visits.hold(hold);
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var approval = pool.submit(() -> raceAction(owner, hold.id(), "approve", null, barrier));
            var cancellation = pool.submit(() -> raceAction(buyer, hold.id(), "cancel", null, barrier));
            assertThat(cancellation.get(20, TimeUnit.SECONDS)).isTrue();
            approval.get(20, TimeUnit.SECONDS);
        }
        assertThat(state(hold.id())).isEqualTo("CANCELLED");
        assertThat(db.queryForObject("select count(*) from gg_visits where id=?", Integer.class, hold.id())).isOne();
    }

    @Test
    void customerCancellationAndRescheduleSerialize() throws Exception {
        var hold = ordered();
        long buyer = db.queryForObject("select customer from gg_visits where id=?", Long.class, hold.id());
        doReturn(List.of(payment("captured", 500))).when(gateway).payments("order_" + shop);
        visits.action(hold.id(), "sync", null);
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var move = pool.submit(() -> raceAction(buyer, hold.id(), "reschedule",
                new Visits.Decision("move", bookingTime().plusSeconds(3600)), barrier));
            var cancellation = pool.submit(() -> raceAction(buyer, hold.id(), "cancel", null, barrier));
            assertThat(cancellation.get(20, TimeUnit.SECONDS)).isTrue();
            move.get(20, TimeUnit.SECONDS);
        }
        assertThat(state(hold.id())).isEqualTo("CANCELLED");
        assertThat(db.queryForObject("select count(*) from visit_refunds where visit=?", Integer.class, hold.id())).isOne();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {1, 5, 10, 25, 50})
    void singleSlotContention(int buyers) throws Exception {
        prepare();
        var attempts = new ArrayList<Callable<Boolean>>();
        var gate = new CyclicBarrier(buyers);
        for (int i = 0; i < buyers; i++) {
            long customer = user(slug + i + "@example.invalid", "CUSTOMER");
            login(customer);
            var hold = request(false);
            attempts.add(() -> tryHold(customer, hold, gate));
        }
        try (var pool = Executors.newFixedThreadPool(buyers)) {
            long start = System.nanoTime();
            int winners = 0;
            for (var result : pool.invokeAll(attempts, 45, TimeUnit.SECONDS)) {
                if (result.get()) winners++;
            }
            System.out.printf("slot contenders=%d winners=%d elapsedMs=%d%n", buyers, winners,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
            assertThat(winners).isOne();
        }
        assertThat(db.queryForObject("select count(*) from gg_visits where shop=?", Integer.class, shop))
            .isOne();
    }

    @Test
    void concurrentCustomers() throws Exception {
        prepare();
        long first = user(slug + "1@example.invalid", "CUSTOMER"),
            second = user(slug + "2@example.invalid", "CUSTOMER");
        login(first);
        var h = request(false);
        login(second);
        var other = request(false);
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> tryHold(first, h, gate));
            var two = pool.submit(() -> tryHold(second, other, gate));
            assertThat(
                List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS))
            ).containsExactlyInAnyOrder(true, false);
        }
        assertThat(
            db.queryForObject("select count(*) from gg_visits where shop=?", Integer.class, shop)
        ).isOne();
    }

    @Test
    void expiryRecoveryAndIsolation() {
        prepare();
        long buyer = user(slug + "buyer@example.invalid", "CUSTOMER");
        login(buyer);
        var h = request(false);
        visits.hold(h);
        login(user(slug + "foreign@example.invalid", "OWNER"));
        assertThatThrownBy(() -> visits.action(h.id(), "approve", null)).isInstanceOf(
            AccessDeniedException.class
        );
        assertThat(visits.list(true, false).toString()).doesNotContain(h.id().toString());
        db.update("update gg_visits set deadline=now()-interval '1 second' where id=?", h.id());
        new VisitExpiry(new SalonAccess(db)).release();
        assertThat(state(h.id())).isEqualTo("EXPIRED");
        login(owner);
        visits.policy(shop, true);
        login(buyer);
        var next = request(true);
        visits.hold(next);
        assertThat(state(next.id())).isEqualTo("PAY");
        db.update("update gg_visits set deadline=now()-interval '1 second' where id=?", next.id());
        new VisitExpiry(new SalonAccess(db)).release();
        assertThat(state(next.id())).isEqualTo("EXPIRED");
    }

    @Autowired
    PlatformTransactionManager transactions;

    @Test
    void lostDatabaseConnectionRollsBackWriteAndPoolRecovers() {
        prepare();
        String original = db.queryForObject("select name from shops where id=?", String.class, shop);
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            db.update("update shops set name='Transient write' where id=?", shop);
            db.queryForObject("select pg_terminate_backend(pg_backend_pid())", Boolean.class);
        })).isInstanceOf(RuntimeException.class);
        assertThat(db.queryForObject("select name from shops where id=?", String.class, shop)).isEqualTo(original);
        db.update("update shops set name='Recovered write' where id=?", shop);
        assertThat(db.queryForObject("select name from shops where id=?", String.class, shop))
            .isEqualTo("Recovered write");
    }

    @Test
    void holdDoesNotWaitForAnotherSalonsExpiredRow() throws Exception {
        prepare();
        login(user(slug + "-other-buyer@example.invalid", "CUSTOMER"));
        var unrelated = request(false);
        visits.hold(unrelated);

        // Set up a new salon using the existing independent fixture, then reserve its slot.
        createSalonFixture();
        prepare();
        long previous = user(slug + "-previous@example.invalid", "CUSTOMER");
        login(previous);
        var stale = request(false);
        visits.hold(stale);
        db.update("update gg_visits set deadline=now()-interval '1 second' where id=?", stale.id());

        login(user(slug + "-buyer@example.invalid", "CUSTOMER"));
        var replacement = request(false);
        db.update("update gg_visits set deadline=now()+interval '3 seconds' where id=?", unrelated.id());
        try (var connection = Objects.requireNonNull(db.getDataSource()).getConnection()) {
            connection.setAutoCommit(false);
            try (var lock = connection.prepareStatement("select state from gg_visits where id=? for update")) {
                lock.setObject(1, unrelated.id());
                try (var row = lock.executeQuery()) {
                    assertThat(row.next()).isTrue();
                    assertThat(row.getString(1)).isEqualTo("REQUESTED");
                }
                try (var wait = connection.createStatement()) {
                    wait.execute("select pg_sleep(3)");
                }
                new TransactionTemplate(transactions).executeWithoutResult(status -> {
                    db.execute("set local lock_timeout='500ms'");
                    visits.hold(replacement);
                });
                assertThat(state(replacement.id())).isEqualTo("REQUESTED");
                assertThat(state(stale.id())).isEqualTo("EXPIRED");
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    void webhookWithoutSession() throws Exception {
        gateway.key = "rzp_test_fixture";
        gateway.hook = "fixture";
        byte[] body = "{}".getBytes();
        mvc.perform(
            post("/api/v1/visits/webhook")
                .contentType("application/json")
                .content(body)
                .header("X-Razorpay-Signature", sign(body))
        ).andExpect(status().isOk());
        mvc.perform(
            post("/api/v1/visits/webhook")
                .contentType("application/json")
                .content(body)
                .header("X-Razorpay-Signature", "bad")
        ).andExpect(status().is4xxClientError());
    }

    @Test
    void feeTamperingAndMultipleServices() {
        prepare();
        long another = db.queryForObject(
            "insert into shop_services(shop_id,name,category,price,duration,buffer,status) values(?,'Wash','HAIR',20,15,5,'ACTIVE') returning id",
            Long.class,
            shop
        );
        assignments.assign(shop, staff, another, new AssignmentService.Link(null, null, true, null));
        login(user(slug + "buyer@example.invalid", "CUSTOMER"));
        var p = new Allocation.Pick(
            shop,
            0,
            0,
            List.of(sid, another),
            Allocation.Mode.FASTEST,
            bookingTime()
        );
        var q = visits.quote(p);
        assertThat(q.completion()).isEqualTo(bookingTime().plusSeconds(2700));
        assertThat(q.price()).isEqualByComparingTo("30");
        assertThatThrownBy(() ->
            visits.hold(
                new Visits.Hold(
                    UUID.randomUUID(),
                    q.pick(),
                    BigDecimal.ONE,
                    q.release(),
                    false,
                    "",
                    100,
                    false
                )
            )
        ).isInstanceOf(RuntimeException.class);
    }

    @Test
    void demoBookingSeed() {
        var seed = new BookingDemo(
            db,
            new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(4)
        );
        seed.password = UUID.randomUUID().toString();
        seed.seed();
        seed.seed();
        assertThat(
            db.queryForObject(
                "select count(*) from users where email like 'gg05-%@example.invalid'",
                Integer.class
            )
        ).isEqualTo(12);
        assertThat(
            db.queryForObject("select count(*) from shops where slug like 'gg05-demo-%'", Integer.class)
        ).isEqualTo(2);
    }

    @Test
    void capturedCancellationRefund() throws Exception {
        var h = ordered();
        String pid = "pay_" + shop;
        doReturn(List.of(payment("captured", 500)))
            .when(gateway)
            .payments("order_" + shop);
        visits.action(h.id(), "sync", null);
        login(owner);
        visits.action(h.id(), "stop", null);
        doReturn(Map.of("payment_id", pid, "id", "rfnd_" + shop, "amount", 500, "status", "processed"))
            .when(gateway)
            .refund(pid, 500);
        var queue = new RefundQueue(new SalonAccess(db), gateway, new FinancialLedger(db), transactions);
        queue.enabled = true;
        db.update("update visit_refunds set updated=now()-interval '1 year' where payment=?", pid);
        new TransactionTemplate(transactions).executeWithoutResult(status -> queue.dispatch());
        assertThat(
            db.queryForObject("select status from visit_refunds where payment=?", String.class, pid)
        ).isEqualTo("PROCESSED");
        assertThat(db.queryForObject("select count(*) from financial_journals where event_key=?", Integer.class, "refund:rfnd_" + shop)).isOne();
        assertThat(db.queryForList("select new_status from visit_refund_events where payment=? order by id", String.class, pid))
            .containsExactly("QUEUED", "REVIEW", "PROCESSED");
        assertThat(db.queryForObject("""
            select sum(e.amount_paise) filter(where e.side='DR')=sum(e.amount_paise) filter(where e.side='CR')
            from financial_entries e join financial_journals j on j.id=e.journal_id where j.event_key=?
            """, Boolean.class, "refund:rfnd_" + shop)).isTrue();
    }

    @Test
    void failingRefundDoesNotBlockLaterRefunds() {
        var hold = ordered();
        String first = "pay_retry_" + shop;
        String second = "pay_next_" + shop;
        db.update(
            """
            insert into visit_refunds(payment,visit,amount,status,reason,updated)
            values(?,?,500,'QUEUED','fixture',now()-interval '101 years'),
                  (?,?,500,'QUEUED','fixture',now()-interval '100 years')
            """,
            first,
            hold.id(),
            second,
            hold.id()
        );
        when(gateway.refund(first, 500)).thenThrow(
            new org.springframework.web.client.ResourceAccessException("fixture timeout")
        );
        doReturn(Map.of("payment_id", second, "id", "rfnd_next_" + shop, "amount", 500, "status", "processed"))
            .when(gateway)
            .refund(second, 500);
        var queue = new RefundQueue(new SalonAccess(db), gateway, new FinancialLedger(db), transactions);
        queue.enabled = true;

        new TransactionTemplate(transactions).executeWithoutResult(status -> queue.dispatch());
        assertThat(db.queryForMap(
            "select status,attempts,retry_at>now() as waiting from visit_refunds where payment=?", first
        )).containsEntry("status", "REVIEW").containsEntry("attempts", 1);
        new TransactionTemplate(transactions).executeWithoutResult(status -> queue.dispatch());
        assertThat(db.queryForObject("select status from visit_refunds where payment=?", String.class, second))
            .isEqualTo("PROCESSED");
        verify(gateway, times(1)).refund(first, 500);
    }

    @Test
    void uncertainRefundTimeoutRequiresReviewBeforeAnotherProviderPost() {
        var hold = ordered();
        String payment = "pay_uncertain_" + shop;
        db.update("insert into visit_refunds(payment,visit,amount,status,reason) values(?,?,500,'QUEUED','fixture')",
            payment, hold.id());
        db.update("update visit_refunds set updated=now()-interval '1000 years' where payment=?", payment);
        when(gateway.refund(payment, 500)).thenThrow(
            new org.springframework.web.client.ResourceAccessException("synthetic timeout"));
        var queue = new RefundQueue(new SalonAccess(db), gateway, new FinancialLedger(db), transactions);
        queue.enabled = true;

        new TransactionTemplate(transactions).executeWithoutResult(status -> queue.dispatch());
        assertThat(db.queryForMap("select status,attempts from visit_refunds where payment=?", payment))
            .containsEntry("status", "REVIEW").containsEntry("attempts", 1);
        new TransactionTemplate(transactions).executeWithoutResult(status -> queue.dispatch());
        verify(gateway, times(1)).refund(payment, 500);
    }

    @Test
    void interruptedRefundRemainsReviewBeforeAnotherWorkerRuns() {
        var hold = ordered();
        String payment = "pay_interrupted_" + shop;
        db.update("insert into visit_refunds(payment,visit,amount,status,reason) values(?,?,500,'QUEUED','fixture')",
            payment, hold.id());
        db.update("update visit_refunds set updated=now()-interval '1000 years' where payment=?", payment);
        doThrow(new AssertionError("synthetic worker interruption")).when(gateway).refund(payment, 500);
        var queue = new RefundQueue(new SalonAccess(db), gateway, new FinancialLedger(db), transactions);
        queue.enabled = true;

        assertThatThrownBy(() -> new TransactionTemplate(transactions)
            .executeWithoutResult(status -> queue.dispatch())).isInstanceOf(AssertionError.class);
        assertThat(db.queryForObject("select status from visit_refunds where payment=?", String.class, payment))
            .isEqualTo("REVIEW");
        queue.dispatch();
        verify(gateway, times(1)).refund(payment, 500);
    }

    @Test
    void competingRefundWorkersClaimQueuedPaymentOnce() throws Exception {
        var hold = ordered();
        String payment = "pay_workers_" + shop;
        db.update("insert into visit_refunds(payment,visit,amount,status,reason,updated) values(?,?,500,'QUEUED','fixture',now()-interval '101 years')",
            payment, hold.id());
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            entered.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Refund worker was not released");
            return Map.of("payment_id", payment, "id", "rfnd_workers_" + shop, "amount", 500, "status", "pending");
        }).when(gateway).refund(payment, 500);
        var queue = new RefundQueue(new SalonAccess(db), gateway, new FinancialLedger(db), transactions);
        queue.enabled = true;
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> queue.dispatch()));
            try {
                assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
                var second = pool.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> queue.dispatch()));
                second.get(10, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
            first.get(10, TimeUnit.SECONDS);
        }
        verify(gateway, times(1)).refund(payment, 500);
        assertThat(db.queryForMap("select status,attempts from visit_refunds where payment=?", payment))
            .containsEntry("status", "PENDING").containsEntry("attempts", 1);
    }

    @Test
    void resourceExclusions() {
        prepare();
        long buyer = user(slug + "buyer@example.invalid", "CUSTOMER");
        login(buyer);
        var h = request(false);
        visits.hold(h);
        login(owner);
        long seat = (long) chairs.save(shop, null, chair(2)).get("id");
        long second = db.queryForObject(
            "insert into shop_staff(shop_id,user_id,display_name,bookable) values(?,?,'Other',true) returning id",
            Long.class,
            shop,
            customer
        );
        String insert =
            "insert into gg_visits(id,shop,staff,chair,service,starts,finishes,released,price,token,notes,state,deadline,source) select gen_random_uuid(),shop,?,?,service,starts,finishes,released,price,0,'','CONFIRMED',deadline,'WALK_IN' from gg_visits where id=?";
        assertThatThrownBy(() -> db.update(insert, staff, seat, h.id())).isInstanceOf(
            org.springframework.dao.DataIntegrityViolationException.class
        );
        assertThatThrownBy(() -> db.update(insert, second, cid, h.id())).isInstanceOf(
            org.springframework.dao.DataIntegrityViolationException.class
        );
        assertThatThrownBy(() ->
            db.update(
                "insert into gg_visits(id,shop,staff,chair,customer,service,starts,finishes,released,price,token,notes,state,deadline,payment) select gen_random_uuid(),shop,?,?,customer,service,starts,finishes,released,price,token,'','CONFIRMED',deadline,'pay_'||shop from gg_visits where id=?",
                second,
                seat,
                h.id()
            )
        ).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(() ->
            db.update(
                "insert into chair_unavailability(shop_id,chair_id,starts,ends,reason,created_by) select shop,chair,starts,finishes,'clean',? from gg_visits where id=?",
                owner,
                h.id()
            )
        ).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void duplicateCaptureNeedsRefund() {
        var h = ordered();
        var duplicate = new HashMap<>(payment("captured", 500));
        duplicate.put("id", "pay_extra" + shop);
        doReturn(List.of(payment("captured", 500), duplicate))
            .when(gateway)
            .payments("order_" + shop);
        visits.action(h.id(), "sync", null);
        visits.action(h.id(), "sync", null);
        assertThat(state(h.id())).isEqualTo("CONFIRMED");
        assertThat(
            db.queryForObject("select count(*) from visit_refunds where visit=?", Integer.class, h.id())
        ).isOne();
    }

    @Test
    void alternateAndAssignment() {
        prepare();
        long buyer = user(slug + "buyer@example.invalid", "CUSTOMER");
        login(buyer);
        var h = request(false);
        visits.hold(h);
        login(owner);
        var alternate = bookingTime().plusSeconds(3600);
        visits.action(h.id(), "propose", new Visits.Decision("Try later", alternate));
        login(buyer);
        visits.action(h.id(), "acceptProposal", null);
        assertThat(
            db
                .queryForObject("select starts from gg_visits where id=?", java.sql.Timestamp.class, h.id())
                .toInstant()
        ).isEqualTo(alternate);
        login(customer);
        assertThatThrownBy(() -> visits.action(h.id(), "checkin", null)).isInstanceOf(
            AccessDeniedException.class
        );
    }

    @Test
    void serviceLifecycle() {
        prepare();
        var w = new Visits.Walk(
            UUID.randomUUID(),
            new Allocation.Pick(shop, staff, cid, List.of(sid), Allocation.Mode.SPECIFIC, bookingTime()),
            "Guest",
            null,
            "CASH",
            false
        );
        visits.walk(w);
        db.update(
            "update gg_visits set starts=now()-interval '1 minute',finishes=now()+interval '29 minutes',released=now()+interval '35 minutes' where id=?",
            w.id()
        );
        visits.action(w.id(), "checkin", null);
        visits.action(w.id(), "start", null);
        visits.action(w.id(), "finish", null);
        assertThat(state(w.id())).isEqualTo("DONE");
        assertThat(reviews.status(w.id())).containsEntry("available",false);
        assertThatThrownBy(() -> visits.action(w.id(), "stop", null)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void receptionistIsExplicitAndRevocable() {
        prepare();
        long worker = db.queryForObject(
            "insert into shop_staff(shop_id,user_id,display_name,bookable) values(?,?,'Desk',false) returning id",
            Long.class,
            shop,
            customer
        );
        login(customer);
        assertThatThrownBy(() -> visits.walkMenu(shop)).isInstanceOf(AccessDeniedException.class);
        login(owner);
        visits.reception(shop, worker, true);
        login(customer);
        assertThat(visits.list(false, true).toString()).contains("Studio");
        var w = new Visits.Walk(
            UUID.randomUUID(),
            new Allocation.Pick(shop, staff, cid, List.of(sid), Allocation.Mode.SPECIFIC, bookingTime()),
            "Guest",
            null,
            "UPI",
            false
        );
        visits.walk(w);
        assertThat(visits.list(false, true).toString()).doesNotContain(w.id().toString());
        assertThatThrownBy(() -> visits.action(w.id(), "stop", null)).isInstanceOf(
            AccessDeniedException.class
        );
        login(owner);
        visits.reception(shop, worker, false);
        login(customer);
        assertThatThrownBy(() -> visits.walk(w)).isInstanceOf(AccessDeniedException.class);
    }

    @Autowired
    BookingOptions options;

    @Test
    void optionsRequireSetup() {
        assertThat(options.readiness(shop)).contains(
            "No active services configured.",
            "No active chair available."
        );
        prepare();
        assertThat(options.readiness(shop)).isEmpty();
        login(user(slug + "select@example.invalid", "CUSTOMER"));
        var result = options.options(slug);
        assertThat(result.offers()).hasSize(1);
        assertThat(result.offers().getFirst())
            .containsEntry("service", sid)
            .containsEntry("staff", staff)
            .containsKeys("price", "duration");
        assertThat(options.options(slug + "-unknown").missing()).contains("Salon temporarily unavailable.");
        assertThatThrownBy(() -> options.readiness(shop)).isInstanceOf(AccessDeniedException.class);
    }

    @Autowired
    BookingInbox inbox;

    @Autowired MarketingPreferences marketingPreferences;
    @Autowired PromotionalCampaignWorker promotionalCampaignWorker;
    @Autowired PromotionalNotices promotionalNotices;
    @Autowired PromotionalEmailWorker promotionalEmailWorker;
    @Autowired PromotionalUnsubscribe promotionalUnsubscribe;

    private long marketingCustomer() {
        long buyer = user(slug + "-marketing@example.invalid", "CUSTOMER");
        login(buyer);
        return buyer;
    }

    private long publishedSalonOffer(long admin) {
        long id=db.queryForObject("""
            insert into salon_offers(shop,code,name,kind,discount_bps,budget_paise,max_redemptions,
              starts_at,ends_at,created_by)
            values(?,?,?,'PERCENT',2000,100000,100,now()-interval '1 day',
              now()+interval '7 days',?) returning id
            """,Long.class,shop,"SAVE"+UUID.randomUUID().toString().substring(0,8),
            "Haircut offer",owner);
        db.update("update salon_offers set status='ACTIVE',approved_by=? where id=?",admin,id);
        return id;
    }

    private void drainPromotionalCampaign(long offer, String kind) {
        for (int i=0;i<1000;i++) {
            String status=db.queryForObject("select status from promotional_campaigns where kind=? and offer_id=?",
                String.class,kind,offer);
            if ("DONE".equals(status)) return;
            promotionalCampaignWorker.processOneBatch();
        }
        fail("Promotional campaign did not complete within the test bound");
    }

    @Test
    void promotionalConsentDefaultsOffAndRejectsMassAssignment() {
        long buyer=marketingCustomer();
        assertThat(marketingPreferences.get()).containsEntry("favouriteOffers",false)
            .containsEntry("platformOffers",false).containsEntry("promotionalEmail",false);
        assertThatThrownBy(() -> marketingPreferences.update(Map.of("role","ADMIN")))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(marketingPreferences.update(Map.of("favouriteOffers",true)))
            .containsEntry("favouriteOffers",true).containsEntry("platformOffers",false);
        assertThat(db.queryForObject("select count(*) from marketing_consent_changes where recipient=?",
            Integer.class,buyer)).isOne();
        assertThat(marketingPreferences.update(Map.of("favouriteOffers",false)))
            .containsEntry("favouriteOffers",false);
        assertThat(db.queryForObject("select favourite_enabled_at from marketing_preferences where recipient=?",
            java.sql.Timestamp.class,buyer)).isNull();
    }

    @Test
    void promotionalFanoutRequiresPublicationFavouriteAndPriorConsent() {
        long buyer=marketingCustomer();
        db.update("insert into customer_favourites(customer,shop) values(?,?)",buyer,shop);
        marketingPreferences.update(Map.of("favouriteOffers",true));
        long admin=user(slug+"-marketing-admin@example.invalid","ADMIN");
        long offer=publishedSalonOffer(admin);
        drainPromotionalCampaign(offer,"SALON");
        assertThat(db.queryForObject("""
            select count(*) from promotional_inbox n join promotional_campaigns c on c.id=n.campaign
            where c.kind='SALON' and c.offer_id=? and n.recipient=?
            """,Integer.class,offer,buyer)).isOne();
        assertThat(promotionalNotices.page(0).get("rows").toString()).contains("Haircut offer");
        marketingPreferences.update(Map.of("favouriteOffers",false));
        assertThat(db.queryForObject("select favourite_offers from marketing_preferences where recipient=?",
            Boolean.class,buyer)).isFalse();
    }

    @Test
    void promotionalEmailRechecksConsentAndUnsubscribeGetIsReadOnly() {
        long buyer=marketingCustomer();
        db.update("insert into customer_favourites(customer,shop) values(?,?)",buyer,shop);
        marketingPreferences.update(Map.of("favouriteOffers",true,"promotionalEmail",true));
        long admin=user(slug+"-marketing-admin@example.invalid","ADMIN");
        long offer=publishedSalonOffer(admin);
        drainPromotionalCampaign(offer,"SALON");
        db.update("update promotional_inbox set retry_at=now()+interval '1 day' where recipient<>?",buyer);
        clearInvocations(mail);
        promotionalEmailWorker.site="https://example.invalid";
        assertThat(promotionalEmailWorker.deliverOne()).isTrue();
        var sent=org.mockito.ArgumentCaptor.forClass(EmailMessage.class);
        verify(mail).send(sent.capture());
        String text=sent.getValue().textBody();
        assertThat(text).contains("Haircut offer","Unsubscribe: ");
        String token=text.substring(text.lastIndexOf("token=")+6).split("\\s",2)[0];
        promotionalUnsubscribe.preview(token);
        assertThat(marketingPreferences.get()).containsEntry("promotionalEmail",true);
        promotionalUnsubscribe.confirm(new PromotionalUnsubscribe.Token(token));
        assertThat(marketingPreferences.get()).containsEntry("promotionalEmail",false);
        promotionalUnsubscribe.confirm(new PromotionalUnsubscribe.Token(token));
        assertThat(marketingPreferences.get()).containsEntry("promotionalEmail",false);
    }

    @Test
    void promotionalAudienceDoesNotExpandAfterPublicationOrDuplicateOnEdit() {
        long buyer=marketingCustomer();
        db.update("insert into customer_favourites(customer,shop) values(?,?)",buyer,shop);
        long admin=user(slug+"-marketing-admin@example.invalid","ADMIN");
        long offer=publishedSalonOffer(admin);
        marketingPreferences.update(Map.of("favouriteOffers",true));
        db.update("update salon_offers set name='Edited title' where id=?",offer);
        drainPromotionalCampaign(offer,"SALON");
        assertThat(db.queryForObject("select count(*) from promotional_campaigns where kind='SALON' and offer_id=?",
            Integer.class,offer)).isOne();
        assertThat(db.queryForObject("""
            select count(*) from promotional_inbox n join promotional_campaigns c on c.id=n.campaign
            where c.offer_id=? and c.kind='SALON' and n.recipient=?
            """,Integer.class,offer,buyer)).isZero();
    }

    @Test
    void barberOnlySaveDoesNotJoinSalonOfferAudience() {
        long buyer=marketingCustomer();
        db.update("insert into customer_favourites(customer,shop,staff) values(?,?,?)",buyer,shop,staff);
        marketingPreferences.update(Map.of("favouriteOffers",true,"promotionalEmail",true));
        long admin=user(slug+"-marketing-admin@example.invalid","ADMIN");
        long offer=publishedSalonOffer(admin);
        drainPromotionalCampaign(offer,"SALON");
        assertThat(db.queryForObject("""
            select count(*) from promotional_inbox n join promotional_campaigns c on c.id=n.campaign
            where c.kind='SALON' and c.offer_id=? and n.recipient=?
            """,Integer.class,offer,buyer)).isZero();
    }

    @Test
    void futureOfferWaitsAndWithdrawnOfferCannotEmail() {
        long buyer=marketingCustomer();
        db.update("insert into customer_favourites(customer,shop) values(?,?)",buyer,shop);
        marketingPreferences.update(Map.of("favouriteOffers",true,"promotionalEmail",true));
        long admin=user(slug+"-marketing-admin@example.invalid","ADMIN");
        long offer=publishedSalonOffer(admin);
        db.update("update salon_offers set starts_at=now()+interval '2 days' where id=?",offer);
        promotionalCampaignWorker.processOneBatch();
        assertThat(db.queryForObject("select count(*) from promotional_inbox n join promotional_campaigns c on c.id=n.campaign where c.offer_id=? and n.recipient=?",
            Integer.class,offer,buyer)).isZero();
        db.update("update salon_offers set starts_at=now()-interval '1 day' where id=?",offer);
        drainPromotionalCampaign(offer,"SALON");
        assertThat(db.queryForObject("select count(*) from promotional_inbox n join promotional_campaigns c on c.id=n.campaign where c.offer_id=? and n.recipient=?",
            Integer.class,offer,buyer)).isOne();
        db.update("update salon_offers set status='PAUSED' where id=?",offer);
        db.update("update promotional_inbox set retry_at=now()+interval '1 day' where recipient<>?",buyer);
        clearInvocations(mail);
        assertThat(promotionalEmailWorker.deliverOne()).isTrue();
        verify(mail,never()).send(any());
    }

    @Test
    void platformPromotionExcludesCommissionWaiverAndOtherRoles() {
        long buyer=marketingCustomer();
        marketingPreferences.update(Map.of("platformOffers",true));
        long admin=user(slug+"-marketing-admin@example.invalid","ADMIN");
        for (String benefit: List.of("CUSTOMER_FEE_WAIVER","COMMISSION_WAIVER"))
            db.update("""
                insert into offer_campaigns(code,name,benefit,budget_paise,max_redemptions,
                  starts_at,ends_at,status,created_by)
                values(?,?,?,100000,100,now()-interval '1 day',now()+interval '7 days','ACTIVE',?)
                """,("PL"+UUID.randomUUID().toString().substring(0,8)).toUpperCase(),
                "Platform offer",benefit,admin);
        long platformOffer=db.queryForObject("select id from offer_campaigns where created_by=? and benefit='CUSTOMER_FEE_WAIVER'",
            Long.class,admin);
        drainPromotionalCampaign(platformOffer,"PLATFORM");
        assertThat(db.queryForObject("select count(*) from promotional_campaigns where kind='PLATFORM' and offer_id in (select id from offer_campaigns where created_by=?)",
            Integer.class,admin)).isOne();
        assertThat(db.queryForObject("select count(*) from promotional_inbox where recipient=?",Integer.class,buyer)).isOne();
        assertThat(db.queryForObject("select count(*) from promotional_inbox where recipient in (?,?)",Integer.class,owner,customer)).isZero();
    }

    @Test
    void promotionalPreferencesAndNoticesStayCustomerScoped() {
        long buyerA=marketingCustomer();
        marketingPreferences.update(Map.of("favouriteOffers",true));
        long buyerB=user(slug+"-marketing-b@example.invalid","CUSTOMER");
        login(buyerB);
        assertThat(marketingPreferences.get()).containsEntry("favouriteOffers",false);
        db.update("insert into promotional_campaigns(kind,offer_id,audience_max_id) values('SALON',?,?)",
            987654321L,buyerB);
        long campaign=db.queryForObject("select max(id) from promotional_campaigns",Long.class);
        long notice=db.queryForObject("insert into promotional_inbox(campaign,recipient) values(?,?) returning id",
            Long.class,campaign,buyerA);
        assertThat((List<?>)promotionalNotices.page(0).get("rows")).isEmpty();
        assertThatThrownBy(() -> promotionalNotices.read(notice))
            .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test
    void exhaustedSalonOfferCannotBeDeliveredAsAvailable() {
        long buyer=marketingCustomer();
        db.update("insert into customer_favourites(customer,shop) values(?,?)",buyer,shop);
        marketingPreferences.update(Map.of("favouriteOffers",true,"promotionalEmail",true));
        long admin=user(slug+"-marketing-admin@example.invalid","ADMIN");
        long offer=publishedSalonOffer(admin);
        drainPromotionalCampaign(offer,"SALON");
        long notice=db.queryForObject("""
            select n.id from promotional_inbox n join promotional_campaigns c on c.id=n.campaign
            where c.kind='SALON' and c.offer_id=? and n.recipient=?
            """,Long.class,offer,buyer);
        db.update("update salon_offers set spent_paise=budget_paise where id=?",offer);
        assertThat(promotionalNotices.detail(notice)).containsEntry("available",false);
        db.update("update promotional_inbox set retry_at=now()+interval '1 day' where recipient<>?",buyer);
        clearInvocations(mail);
        assertThat(promotionalEmailWorker.deliverOne()).isTrue();
        verify(mail,never()).send(any());
    }

    long unread() {
        return ((Number) ((Map<?, ?>) inbox.count()).get("unread")).longValue();
    }

    @Test
    void confirmationFanout() throws Exception {
        var h = ordered();
        long buyer = db.queryForObject("select customer from gg_visits where id=?", Long.class, h.id());
        db.update("update shop_staff set user_id=? where id=?", customer, staff);
        long unrelated = user(slug + "unrelated@example.invalid", "STAFF");
        db.update(
            "insert into shop_staff(shop_id,user_id,display_name) values(?,?,'Unrelated')",
            shop,
            unrelated
        );
        inbox.all();
        var bytes = new tools.jackson.databind.ObjectMapper().writeValueAsBytes(
            Map.of(
                "event",
                "payment.captured",
                "payload",
                Map.of("payment", Map.of("entity", payment("captured", 500)))
            )
        );
        payments.webhook(bytes, sign(bytes));
        payments.webhook(bytes, sign(bytes));
        assertThat(state(h.id())).isEqualTo("CONFIRMED");
        assertThat(unread()).isEqualTo(2);
        assertThat(inbox.page(0).toString()).contains("/account/bookings/" + h.id());
        long notice = db.queryForObject(
            "select id from booking_inbox where recipient=? and visit=? and event='CONFIRMED'",
            Long.class,
            buyer,
            h.id()
        );
        login(unrelated);
        assertThat(unread()).isZero();
        assertThatThrownBy(() -> inbox.mark(notice)).isInstanceOf(AccessDeniedException.class);
        login(owner);
        assertThat(unread()).isEqualTo(2);
        assertThat(visits.list(true, false).toString()).contains(h.id().toString());
        inbox.all();
        assertThat(unread()).isZero();
        login(customer);
        assertThat(unread()).isOne();
        assertThat(visits.list(false, true).toString()).contains(h.id().toString());
        login(buyer);
        inbox.mark(notice);
        assertThat(unread()).isOne();
        visits.action(h.id(), "reschedule", new Visits.Decision("move", bookingTime().plusSeconds(3600)));
        visits.action(h.id(), "cancel", null);
        for (long recipient : List.of(buyer, owner, customer)) {
            login(recipient);
            assertThat(inbox.page(0).toString()).contains("RESCHEDULED", "CANCELLED");
        }
    }

    @Test
    void manualAudience() {
        prepare();
        long buyer = user(slug + "buyer@example.invalid", "CUSTOMER");
        login(buyer);
        var h = request(false);
        visits.hold(h);
        assertThat(unread()).isOne();
        login(owner);
        assertThat(unread()).isOne();
        visits.action(h.id(), "approve", null);
        assertThat(unread()).isOne();
        login(buyer);
        assertThat(inbox.page(0).toString()).contains("APPROVED", "PAYMENT_REQUIRED");
    }

    @Test
    void emailRetryIsIndependent() {
        var h = ordered();
        db.update("update shop_staff set user_id=? where id=?", customer, staff);
        doReturn(List.of(payment("captured", 500)))
            .when(gateway)
            .payments("order_" + shop);
        visits.action(h.id(), "sync", null);
        db.update(
            "update booking_inbox set retry_at=now()+interval '1 day' where visit<>? or event<>'CONFIRMED'",
            h.id()
        );
        var worker = new VisitNotifications(new SalonAccess(db), mail);
        worker.site = "https://example.invalid";
        doThrow(new RuntimeException("provider unavailable"))
            .doReturn(new DeliveryResult(true, "accepted", "test"))
            .when(mail)
            .send(any());
        assertThat(worker.deliver()).isTrue();
        assertThat(worker.deliver()).isTrue();
        assertThat(worker.deliver()).isTrue();
        assertThat(worker.deliver()).isFalse();
        assertThat(state(h.id())).isEqualTo("CONFIRMED");
        db.update(
            "update booking_inbox set retry_at=now() where visit=? and event='CONFIRMED' and delivery='PENDING'",
            h.id()
        );
        assertThat(worker.deliver()).isTrue();
        assertThat(
            db.queryForList(
                "select attempts from booking_inbox where visit=? and event='CONFIRMED' and delivery='ACCEPTED' and read_at is null",
                Integer.class,
                h.id()
            )
        ).containsExactlyInAnyOrder(2, 1, 1);
    }

    @Test
    void notificationDeliveryRechecksCurrentRoleAndInboxVisibility() {
        var hold = ordered();
        doReturn(List.of(payment("captured", 500))).when(gateway).payments("order_" + shop);
        visits.action(hold.id(), "sync", null);
        long recipient = db.queryForObject("select customer from gg_visits where id=?",Long.class,hold.id());
        db.update("update booking_inbox set retry_at=now()+interval '1 day' where visit=?", hold.id());
        db.update("update booking_inbox set retry_at=now() where recipient=? and visit=? and event='CONFIRMED'",
            recipient, hold.id());
        var worker = new VisitNotifications(new SalonAccess(db), mail);
        worker.site = "https://example.invalid";
        db.update("update users set role='STAFF' where id=?", recipient);
        login(recipient);
        assertThat(inbox.page(0).toString()).doesNotContain(hold.id().toString());
        clearInvocations(mail);
        int due = db.queryForObject("select count(*) from booking_inbox where delivery='PENDING' and retry_at<=now()", Integer.class);
        for (int i = 0; i <= due && db.queryForObject("select count(*) from booking_inbox where recipient=? and visit=? and event='CONFIRMED' and delivery='SKIPPED'", Integer.class, recipient, hold.id()) == 0; i++) {
            if (!worker.deliver()) break;
        }
        String changedRecipientEmail = db.queryForObject("select email from users where id=?", String.class, recipient);
        verify(mail, never()).send(argThat(message -> changedRecipientEmail.equals(message.to())));
        assertThat(db.queryForObject("""
            select count(*) from booking_inbox where recipient=? and visit=? and event='CONFIRMED'
            and delivery='SKIPPED'
            """, Integer.class, recipient, hold.id())).isPositive();
    }

    @Test
    void notificationCreationExcludesRoleChangedOwnerAndStaff() {
        var hold = ordered();
        doReturn(List.of(payment("captured", 500))).when(gateway).payments("order_" + shop);
        db.update("update users set role='CUSTOMER' where id in (?,?)", owner, customer);
        visits.action(hold.id(), "sync", null);
        assertThat(db.queryForObject("""
            select count(*) from booking_inbox where visit=? and event='CONFIRMED'
            and recipient in (?,?)
            """, Integer.class, hold.id(), owner, customer)).isZero();
    }

    @Test
    void competingNotificationWorkersClaimOneDelivery() throws Exception {
        var hold = ordered();
        var previouslyDue = db.queryForList("select id,retry_at from booking_inbox where delivery in ('PENDING','SENDING') and retry_at<=now()");
        db.update("update booking_inbox set retry_at=now()+interval '1 day' where delivery in ('PENDING','SENDING') and retry_at<=now()");
        long id = db.queryForObject("""
            insert into booking_inbox(recipient,shop,visit,audience,event,occurrence,title,message,metadata,retry_at)
            values(?,?,?,'OWNER','CONFIRMED',?,'Fixture','One delivery','{}'::jsonb,now()-interval '1 day') returning id
            """, Long.class, owner, shop, hold.id(), "phase08c-" + UUID.randomUUID());
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            entered.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Notification worker was not released");
            return new DeliveryResult(true, "fixture", "fixture");
        }).when(mail).send(any());
        var worker = new VisitNotifications(new SalonAccess(db), mail);
        worker.site = "https://example.invalid";
        try {
            try (var pool = Executors.newFixedThreadPool(2)) {
                var first = pool.submit(worker::deliver);
                try {
                    assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
                    var second = pool.submit(worker::deliver);
                    assertThat(second.get(10, TimeUnit.SECONDS)).isFalse();
                } finally {
                    release.countDown();
                }
                assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
            }
            verify(mail, times(1)).send(any());
            assertThat(db.queryForMap("select delivery,attempts from booking_inbox where id=?", id))
                .containsEntry("delivery", "ACCEPTED").containsEntry("attempts", 1);
        } finally {
            release.countDown();
            for (var row : previouslyDue)
                db.update("update booking_inbox set retry_at=? where id=?", row.get("retry_at"), row.get("id"));
        }
    }

    @Test
    void remindersFollowChanges() {
        var h = ordered();
        doReturn(List.of(payment("captured", 500)))
            .when(gateway)
            .payments("order_" + shop);
        visits.action(h.id(), "sync", null);
        db.update(
            "update gg_visits set starts=now()+interval '30 minutes',finishes=now()+interval '60 minutes',released=now()+interval '65 minutes' where id=?",
            h.id()
        );
        var worker = new VisitNotifications(new SalonAccess(db), mail);
        worker.send();
        worker.send();
        var expected = db.queryForObject("select starts from gg_visits where id=?",
            java.sql.Timestamp.class, h.id()).toInstant().atZone(ZoneId.of("Asia/Kolkata"))
            .format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm 'IST'", java.util.Locale.ENGLISH));
        assertThat(db.queryForList(
            "select message from booking_inbox where visit=? and event='REMINDER' and not obsolete",
            String.class, h.id())).hasSize(2).allSatisfy(message -> assertThat(message).endsWith(expected));
        assertThat(
            db.queryForObject(
                "select count(*) from booking_inbox where visit=? and event='REMINDER' and not obsolete",
                Integer.class,
                h.id()
            )
        ).isEqualTo(2);
        visits.action(h.id(), "cancel", null);
        assertThat(
            db.queryForObject(
                "select count(*) from booking_inbox where visit=? and event='REMINDER' and not obsolete",
                Integer.class,
                h.id()
            )
        ).isZero();
    }

    @Test
    void reassignmentDoesNotGrantPreviousStaffAccess() {
        var h = ordered();
        db.update("update shop_staff set user_id=? where id=?", customer, staff);
        doReturn(List.of(payment("captured", 500)))
            .when(gateway)
            .payments("order_" + shop);
        visits.action(h.id(), "sync", null);
        long next = user(slug + "other@example.invalid", "STAFF");
        long replacement = db.queryForObject(
            "insert into shop_staff(shop_id,user_id,display_name) values(?,?,'Replacement') returning id",
            Long.class,
            shop,
            next
        );
        db.update("update gg_visits set staff=? where id=?", replacement, h.id());
        assertThat(
            db.queryForObject(
                "select count(*) from booking_inbox where visit=? and event='REASSIGNED'",
                Integer.class,
                h.id()
            )
        ).isEqualTo(4);
        login(customer);
        assertThat(inbox.page(0).toString()).contains("REASSIGNED").doesNotContain("/staff/bookings/");
        assertThat(visits.list(false, true, h.id()).toString()).doesNotContain(h.id().toString());
        login(next);
        assertThat(inbox.page(0).toString()).contains("/staff/bookings/" + h.id());
    }

    @Test
    void failedPaymentAndRefundWebhooks() throws Exception {
        var h = ordered();
        var mapper = new tools.jackson.databind.ObjectMapper();
        byte[] failure = mapper.writeValueAsBytes(
            Map.of(
                "event",
                "payment.failed",
                "payload",
                Map.of("payment", Map.of("entity", payment("failed", 500)))
            )
        );
        payments.webhook(failure, sign(failure));
        assertThat(inbox.page(0).toString()).contains("PAYMENT_FAILED");
        doReturn(List.of(payment("captured", 500)))
            .when(gateway)
            .payments("order_" + shop);
        visits.action(h.id(), "sync", null);
        visits.action(h.id(), "cancel", null);
        db.update(
            "update visit_refunds set status='PENDING',reference=? where visit=?",
            "rfnd_" + shop,
            h.id()
        );
        for (String status : List.of("failed", "processed", "failed")) {
            var entity = Map.of(
                "id",
                "rfnd_" + shop,
                "payment_id",
                "pay_" + shop,
                "status",
                status,
                "amount",
                500
            );
            byte[] raw = mapper.writeValueAsBytes(
                Map.of(
                    "event",
                    "refund." + status,
                    "id",
                    UUID.randomUUID(),
                    "payload",
                    Map.of("refund", Map.of("entity", entity))
                )
            );
            payments.webhook(raw, sign(raw));
        }
        assertThat(
            db.queryForObject("select status from visit_refunds where visit=?", String.class, h.id())
        ).isEqualTo("PROCESSED");
        assertThat(
            db.queryForObject(
                "select count(*) from booking_inbox where visit=? and event='REFUND_PROCESSED'",
                Integer.class,
                h.id()
            )
        ).isEqualTo(2);
        login(owner);
        assertThat(inbox.page(0).toString())
            .contains("REFUND_PROCESSED")
            .doesNotContain("PAYMENT_FAILED", "REFUND_FAILED");
        assertThat(db.queryForObject(
            "select count(*) from booking_inbox where visit=? and event='REFUND_FAILED' and obsolete",
            Integer.class,h.id())).isPositive();
    }

    @Test
    void proposalAndDeclineRelease() {
        prepare();
        long buyer = user(slug + "buyer@example.invalid", "CUSTOMER");
        login(buyer);
        var h = request(false);
        visits.hold(h);
        login(owner);
        visits.action(h.id(), "propose", new Visits.Decision("alternate", bookingTime().plusSeconds(3600)));
        visits.action(h.id(), "decline", new Visits.Decision("cannot accept", null));
        login(buyer);
        assertThat(inbox.page(0).toString()).contains("PROPOSED", "DECLINED");
        visits.hold(request(false));
    }

    @Autowired MediaLibrary media;
    @Autowired VerificationDocuments documents;
    @MockitoBean DocumentVault documentVault;
    @MockitoBean DocumentScanner documentScanner;

    @Test void publicDirectoryRechecksVisibility() {
        mockMedia();
        finish(ticket(new MediaLibrary.Target(MediaLibrary.Kind.COVER,shop,shop)).id());
        long offer=service();
        finish(ticket(new MediaLibrary.Target(MediaLibrary.Kind.SERVICE,shop,offer)).id());
        db.update("update shop_staff set user_id=? where id=?",customer,staff);
        login(customer);
        finish(ticket(new MediaLibrary.Target(MediaLibrary.Kind.BARBER,shop,staff)).id());
        finish(ticket(new MediaLibrary.Target(MediaLibrary.Kind.PORTFOLIO,shop,staff)).id());
        clear();
        assertThat(media.directory(slug)).hasSize(4);
        db.update("update shops set status='SUSPENDED' where id=?",shop);
        assertThat(media.directory(slug)).isEmpty();
        db.update("update shops set status='ACTIVE' where id=?",shop);
        db.update("update shop_services set status='INACTIVE' where id=?",offer);
        assertThat(media.directory(slug)).hasSize(3);
        for(String state:List.of("INACTIVE","ARCHIVED")) {
            db.update("update shop_staff set status=? where id=?",state,staff);
            assertThat(media.directory(slug)).extracting(MediaLibrary.Item::kind).containsExactly(MediaLibrary.Kind.COVER);
        }
        db.update("update shops set status='ARCHIVED' where id=?",shop);
        assertThat(media.directory(slug)).isEmpty();
        media.clean();
        assertThat(db.queryForObject("select count(*) from media_assets where shop=? and state='READY'",Integer.class,shop)).isZero();
    }

    @Test void rejectedFinishHasSafeDiagnosticAndCorrelation() throws Exception {
        mockMedia();
        var grant=ticket(new MediaLibrary.Target(MediaLibrary.Kind.COVER,shop,shop));
        clear();
        doThrow(new BusinessRuleException(ErrorCode.PHOTO_ANIMATED,"Choose a still photo."))
            .when(processor).sanitize(any(),anyInt(),anyInt(),anyLong());
        var csrf=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf();
        var body=mvc.perform(post("/api/v1/media/{id}/finish",grant.id()).with(csrf).with(documentUser(owner, "OWNER"))
            .header("X-Correlation-Id","synthetic-422").contentType("application/octet-stream")
            .content(PhotoIngestionTest.fixture("animated.png")))
            .andExpect(status().is(422)).andExpect(header().string("X-Correlation-Id","synthetic-422"))
            .andExpect(jsonPath("$.code").value("PHOTO_ANIMATED"))
            .andExpect(jsonPath("$.correlationId").value("synthetic-422"))
            .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("gg_"+grant.id(),"object_key","signature","api_key","api_secret");
        verify(storage,never()).upload(any(),any());
        assertThat(db.queryForObject("select state from media_assets where id=?",String.class,grant.id())).isEqualTo("DELETING");
    }

    @Test void uploadSwitchDuringClaims() {
        mockMedia();
        var target=new MediaLibrary.Target(MediaLibrary.Kind.COVER,shop,shop);
        var grant=ticket(target);
        when(storage.enabled()).thenReturn(false);
        assertThatThrownBy(()->ticket(target)).isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(()->finish(grant.id())).isInstanceOf(ServiceUnavailableException.class);
        assertThat(db.queryForObject("select inspections from media_assets where id=?",Integer.class,grant.id())).isZero();
        when(storage.enabled()).thenReturn(true);
        var original=finish(grant.id());
        var replacement=media.authorize(target,34000,"jpg",original.id());
        doAnswer(call->{
            when(storage.enabled()).thenReturn(false);
            return new MediaProvider.Verified(call.getArgument(0),"jpg",800,600,34000,1);
        }).when(storage).upload(any(),any());
        assertThatThrownBy(()->finish(replacement.id())).isInstanceOf(ServiceUnavailableException.class);
        assertThat(media.list(target).items()).containsExactly(original);
        assertThat(db.queryForObject("select state from media_assets where id=?",String.class,replacement.id())).isEqualTo("DELETING");
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor documentUser(long id, String role) {
        // Spring Security Test 7.2 jwt() skips CsrfFilter. Exercise the actual request matcher.
        var token=Jwt.withTokenValue("fixture").header("alg","RS256").subject(Long.toString(id)).build();
        return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
            .authentication(new JwtAuthenticationToken(token,List.of(
    new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test void documentHttpAuthorizationAndHeaders() throws Exception {
        clear();
        var csrf=org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf();
        String path="/api/v1/owner/shops/"+shop+"/documents";
        String adminPath=path.replace("/owner/","/admin/");
        long admin=user(slug+"verifier@example.org","ADMIN");
        byte[] png=PhotoIngestionTest.fixture("still.png");
        when(documentVault.provider()).thenReturn("mock");
        when(documentVault.put(any(),any())).thenReturn(3L);
        when(documentVault.read(anyString(),any(),anyLong())).thenReturn(png);
        when(documentScanner.scan(any())).thenReturn(DocumentScanner.Result.CLEAN);
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(adminPath).with(documentUser(admin, "ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(post(path).with(documentUser(owner, "OWNER")).contentType("image/png").content(png)
            .param("category","OTHER")).andExpect(status().isForbidden());
        verifyNoInteractions(documentScanner);
        mvc.perform(post(path).with(documentUser(owner, "OWNER")).with(csrf).contentType("image/png").content(png)
            .param("category","OTHER")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        UUID id=db.queryForObject("select id from shop_documents where shop_id=?",UUID.class,shop);
        String suffix="/"+id;
        String listing=mvc.perform(get(path).with(documentUser(owner, "OWNER"))).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].scan_state").value("CLEAN")).andReturn().getResponse().getContentAsString();
        assertThat(listing).doesNotContain("storage_key","storage_provider","gg_doc_","https://");
        mvc.perform(get(path+suffix).with(documentUser(customer, "CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get(adminPath+suffix).with(documentUser(admin, "ADMIN"))).andExpect(status().isForbidden());
        verify(documentVault,never()).read(anyString(),any(),anyLong());
        db.update("insert into document_verification_reviewers(user_id) values(?)",admin);
        mvc.perform(get(adminPath+suffix).with(documentUser(admin, "ADMIN"))).andExpect(status().isOk())
            .andExpect(header().string("X-Content-Type-Options","nosniff"))
            .andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("no-store")))
            .andExpect(header().string("Cache-Control",org.hamcrest.Matchers.containsString("private")))
            .andExpect(header().string("Content-Disposition","attachment; filename=verification.png"))
            .andExpect(content().contentType("image/png")).andExpect(content().bytes(png));
        mvc.perform(post(adminPath+suffix+"/decision").with(documentUser(admin, "ADMIN")).with(csrf)
            .param("decision","REJECTED")).andExpect(status().isNoContent());
        db.update("delete from document_verification_reviewers where user_id=?",admin);
        mvc.perform(get(adminPath+suffix).with(documentUser(admin, "ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(delete(path+suffix).with(documentUser(owner, "OWNER")).with(csrf)).andExpect(status().isNoContent());
        mvc.perform(get(path+suffix).with(documentUser(owner, "OWNER"))).andExpect(status().isNotFound());
        verify(documentVault,times(1)).read(anyString(),any(),anyLong());
    }

    @Test void documentScanDeadlineAndExpiredAccess() throws Exception {
        var kind=com.gullygroom.shop.DocumentCategory.OTHER;
        var interrupted=new CountDownLatch(1);
        var input=new org.springframework.mock.web.MockHttpServletRequest();
        input.setContentType("image/png");
        byte[] png=PhotoIngestionTest.fixture("still.png");
        when(documentVault.provider()).thenReturn("mock");
        when(documentVault.put(any(),any())).thenReturn(3L);
        when(documentScanner.scan(any())).thenAnswer(call->{
            try { Thread.sleep(30000); }
            catch(InterruptedException e) { interrupted.countDown(); throw e; }
            return DocumentScanner.Result.CLEAN;
        }).thenReturn(DocumentScanner.Result.CLEAN);
        input.setContent(png);
        var blocked=documents.upload(shop,kind,null,input);
        assertThat(blocked.scan()).isEqualTo(DocumentScanner.Result.FAILED);
        assertThat(interrupted.await(2,TimeUnit.SECONDS)).isTrue();
        input.setContent(png);
        var next=documents.upload(shop,kind,null,input);
        assertThat(next.scan()).isEqualTo(DocumentScanner.Result.CLEAN);
        db.update("update shop_documents set expires_at=now()-interval '1 second' where id=?",next.id());
        assertThatThrownBy(()->documents.download("owner",shop,next.id())).isInstanceOf(ResourceNotFoundException.class);
        verify(documentVault,never()).read(anyString(),any(),anyLong());
    }

    @Test void documentPurgeConcurrentClaims() throws Exception {
        var input = new org.springframework.mock.web.MockHttpServletRequest();
        input.setContentType("image/png");
        input.setContent(PhotoIngestionTest.fixture("still.png"));

        when(documentVault.provider()).thenReturn("mock");
        when(documentVault.put(any(),any())).thenReturn(3L);
        when(documentScanner.scan(any()))
            .thenReturn(DocumentScanner.Result.CLEAN);

        login(owner);
        UUID id = documents.upload(
            shop,com.gullygroom.shop.DocumentCategory.OTHER,
            null,input).id();
        isolateDocumentPurgeFixture(id);

        documents.revoke(shop,id);
        db.update("""
            update shop_documents
            set purge_after=now()-interval '1 second'
            where id=?
            """,id);

        String key = db.queryForObject(
            "select storage_key from shop_documents where id=?",
            String.class,id);

        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new java.util.concurrent.atomic.AtomicInteger();

        when(documentVault.purgeEnabled()).thenReturn(true);

        when(documentVault.exists("mock",key,3L))
            .thenAnswer(invocation -> {
                if(calls.incrementAndGet()==1) {
                    entered.countDown();
                    if(!release.await(15,TimeUnit.SECONDS))
                        throw new AssertionError("Worker release timeout");
                    return true;
                }
                return false;
            });

        var pool = Executors.newFixedThreadPool(2);

        try {
            var first = pool.submit(() -> documents.purgeDocuments());

            assertThat(entered.await(10,TimeUnit.SECONDS)).isTrue();

            UUID claim = db.queryForObject(
                "select purge_claim from shop_documents where id=?",
                UUID.class,id);

            assertThat(claim).isNotNull();

            var second = pool.submit(() -> documents.purgeDocuments());
            second.get(10,TimeUnit.SECONDS);

            assertThat(calls.get()).isEqualTo(1);

            assertThat(db.queryForObject(
                "select purge_claim from shop_documents where id=?",
                UUID.class,id)).isEqualTo(claim);

            release.countDown();
            first.get(15,TimeUnit.SECONDS);

            assertThat(db.queryForObject(
                "select purge_state from shop_documents where id=?",
                String.class,id)).isEqualTo("DELETED");

            verify(documentVault,times(1)).delete("mock",key);
        } finally {
            release.countDown();
            pool.shutdownNow();
            pool.awaitTermination(15,TimeUnit.SECONDS);
        }
    }

    @Test void documentPurgeStaleWorkerFencing() throws Exception {
        var input = new org.springframework.mock.web.MockHttpServletRequest();
        input.setContentType("image/png");
        input.setContent(PhotoIngestionTest.fixture("still.png"));

        when(documentVault.provider()).thenReturn("mock");
        when(documentVault.put(any(),any())).thenReturn(3L);
        when(documentScanner.scan(any()))
            .thenReturn(DocumentScanner.Result.CLEAN);

        login(owner);
        UUID id = documents.upload(
            shop,com.gullygroom.shop.DocumentCategory.OTHER,
            null,input).id();

        documents.revoke(shop,id);
        db.update("""
            update shop_documents
            set purge_after=now()-interval '1 second'
            where id=?
            """,id);

        String key = db.queryForObject(
            "select storage_key from shop_documents where id=?",
            String.class,id);

        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new java.util.concurrent.atomic.AtomicInteger();

        when(documentVault.purgeEnabled()).thenReturn(true);

        when(documentVault.exists("mock",key,3L))
            .thenAnswer(invocation -> {
                if(calls.incrementAndGet()==1) {
                    entered.countDown();
                    if(!release.await(15,TimeUnit.SECONDS))
                        throw new AssertionError("Worker release timeout");
                    return false;
                }
                throw new ServiceUnavailableException(
                    "Synthetic provider failure");
            });

        var pool = Executors.newFixedThreadPool(2);

        try {
            var first = pool.submit(() -> documents.purgeDocuments());

            assertThat(entered.await(10,TimeUnit.SECONDS)).isTrue();

            UUID oldClaim = db.queryForObject(
                "select purge_claim from shop_documents where id=?",
                UUID.class,id);

            assertThat(oldClaim).isNotNull();

            db.update("""
                update shop_documents
                set purge_after=now()-interval '1 second'
                where id=?
                """,id);

            var second = pool.submit(() -> documents.purgeDocuments());
            second.get(10,TimeUnit.SECONDS);

            var before = db.queryForMap("""
                select purge_state,purge_attempts,purge_after,purge_claim
                from shop_documents where id=?
                """,id);

            assertThat(before.get("purge_state")).isEqualTo("PENDING");
            assertThat(((Number)before.get("purge_attempts")).intValue())
                .isEqualTo(1);
            assertThat(before.get("purge_claim")).isNull();

            release.countDown();
            first.get(15,TimeUnit.SECONDS);

            var after = db.queryForMap("""
                select purge_state,purge_attempts,purge_after,purge_claim
                from shop_documents where id=?
                """,id);

            assertThat(after).isEqualTo(before);

        } finally {
            release.countDown();
            pool.shutdownNow();
            pool.awaitTermination(15,TimeUnit.SECONDS);
        }
    }

@Test void documentPurgeExpiredLifecycle() throws Exception {
        var input = new org.springframework.mock.web.MockHttpServletRequest();
        input.setContentType("image/png");
        input.setContent(PhotoIngestionTest.fixture("still.png"));

        when(documentVault.provider()).thenReturn("mock");
        when(documentVault.put(any(),any())).thenReturn(3L);
        when(documentScanner.scan(any()))
            .thenReturn(DocumentScanner.Result.CLEAN);

        login(owner);
        var receipt = documents.upload(
            shop, com.gullygroom.shop.DocumentCategory.OTHER,
            null, input);

        UUID id = receipt.id();
        isolateDocumentPurgeFixture(id);

        String key = db.queryForObject(
            "select storage_key from shop_documents where id=?",
            String.class,id);

        db.update("""
            update shop_documents
            set expires_at=now()-interval '1 second'
            where id=?
            """,id);

        assertThatThrownBy(
            () -> documents.download("owner",shop,id))
            .isInstanceOf(ResourceNotFoundException.class);

        when(documentVault.purgeEnabled()).thenReturn(true);
        when(documentVault.exists("mock",key,3L))
            .thenReturn(true,false);

        documents.purgeDocuments();

        var row = db.queryForMap("""
            select verification_status,purge_state,purge_claim
            from shop_documents where id=?
            """,id);

        assertThat(row.get("verification_status"))
            .isEqualTo("REVOKED");
        assertThat(row.get("purge_state"))
            .isEqualTo("DELETED");
        assertThat(row.get("purge_claim")).isNull();

        documents.purgeDocuments();

        verify(documentVault,times(1)).delete("mock",key);
    }

    private void isolateDocumentPurgeFixture(UUID target) {
        db.update("update shop_documents set purge_after=now()+interval '1 day',expires_at=null where id<>?",target);
    }

    @Test void reconciliationCleansRevokedStratusUploadWithAccessDisabled() {
        UUID id=UUID.randomUUID(), claim=UUID.randomUUID();
        db.update("insert into shop_documents(id,shop_id,category,storage_key,document_type,storage_provider,verification_status,upload_state,upload_claim,upload_deadline,purge_state,purge_after) values(?,?,?,?,?,'stratus:stage','REVOKED','UNCERTAIN',?,now()-interval '1 second','PENDING',now())",
            id,shop,"OTHER","gg_doc_"+id+".bin","image/png",claim);
        when(documentVault.reconciliationEnabled()).thenReturn(true);
        when(documentVault.reconciliationProvider()).thenReturn("stratus:stage");
        when(documentVault.enabled()).thenReturn(false);
        when(documentVault.exists("stratus:stage","gg_doc_"+id+".bin",1L)).thenReturn(true);
        documents.reconcileUploads();
        assertThat(db.queryForObject("select upload_state from shop_documents where id=?",String.class,id)).isEqualTo("ABANDONED");
        assertThat(db.queryForObject("select purge_state from shop_documents where id=?",String.class,id)).isEqualTo("PENDING");
        verify(documentVault,never()).read(anyString(),anyString(),anyLong());
        verifyNoInteractions(documentScanner);
    }

    @Test void uncertainUploadCanBeRecoveredAfterLostPutResponseAndAuditIsIdempotent() throws Exception {
        var input=new org.springframework.mock.web.MockHttpServletRequest();
        input.setContentType("image/png"); input.setContent(PhotoIngestionTest.fixture("still.png"));
        when(documentVault.provider()).thenReturn("mock");
        when(documentVault.put(any(),any())).thenThrow(new ServiceUnavailableException("lost response"));
        when(documentVault.reconciliationEnabled()).thenReturn(true);
        when(documentVault.reconciliationProvider()).thenReturn("mock");
        when(documentVault.enabled()).thenReturn(true);
        when(documentVault.exists(anyString(),anyString(),anyLong())).thenReturn(true);
        byte[] png=PhotoIngestionTest.fixture("still.png");
        when(documentVault.read(anyString(),anyString(),anyLong())).thenReturn(png);
        when(documentScanner.scan(any())).thenReturn(DocumentScanner.Result.CLEAN);
        login(owner);
        assertThatThrownBy(()->documents.upload(shop,com.gullygroom.shop.DocumentCategory.OTHER,null,input)).isInstanceOf(RuntimeException.class);
        UUID id=db.queryForObject("select document_id from document_verification_events where action='UPLOAD_UNCERTAIN' order by event_id desc limit 1",UUID.class);
        isolateDocumentPurgeFixture(id);
        db.update("update shop_documents set upload_deadline=now()-interval '1 second' where id=?",id);
        documents.reconcileUploads(); documents.reconcileUploads();
        assertThat(db.queryForObject("select scan_state from shop_documents where id=?",String.class,id)).isEqualTo("CLEAN");
        assertThat(db.queryForObject("select count(*) from document_verification_events where document_id=? and action='UPLOAD_RECONCILED_CLEAN' and system_event",Integer.class,id)).isEqualTo(1);
    }

    @Test void authenticated404DoesNotAbandonLateUpload() throws Exception {
        UUID id=UUID.randomUUID();
        String key="gg_doc_"+id+".bin";
        db.update("insert into shop_documents(id,shop_id,category,storage_key,document_type,storage_provider,verification_status,upload_state,upload_claim,upload_deadline) values(?,?,?,?,?,'stratus:stage','QUARANTINE','UNCERTAIN',?,now()-interval '1 second')",
            id,shop,"OTHER",key,"image/png",UUID.randomUUID());
        when(documentVault.reconciliationEnabled()).thenReturn(true);
        when(documentVault.reconciliationProvider()).thenReturn("stratus:stage");
        when(documentVault.enabled()).thenReturn(true);
        when(documentVault.exists("stratus:stage",key,1L)).thenReturn(false,true);
        documents.reconcileUploads();
        assertThat(db.queryForObject("select storage_version from shop_documents where id=?",Long.class,id)).isNull();
        db.update("update shop_documents set upload_deadline=now()-interval '1 second' where id=?",id);
        when(documentVault.read("stratus:stage",key,1L)).thenReturn(PhotoIngestionTest.fixture("still.png"));
        when(documentScanner.scan(any())).thenReturn(DocumentScanner.Result.CLEAN);
        documents.reconcileUploads();
        assertThat(db.queryForObject("select scan_state from shop_documents where id=?",String.class,id)).isEqualTo("CLEAN");
    }

    @Test void concurrentReconciliationFencesStaleUploadWorker() throws Exception {
        UUID id=UUID.randomUUID(); String key="gg_doc_"+id+".bin";
        db.update("insert into shop_documents(id,shop_id,category,storage_key,document_type,storage_provider,verification_status,upload_state,upload_claim,upload_deadline) values(?,?,?,?,?,'stratus:stage','QUARANTINE','UNCERTAIN',?,now()-interval '1 second')",
            id,shop,"OTHER",key,"image/png",UUID.randomUUID());
        when(documentVault.reconciliationEnabled()).thenReturn(true);
        when(documentVault.reconciliationProvider()).thenReturn("stratus:stage");
        when(documentVault.enabled()).thenReturn(true);
        var entered=new CountDownLatch(1); var release=new CountDownLatch(1); var calls=new java.util.concurrent.atomic.AtomicInteger();
        when(documentVault.exists("stratus:stage",key,1L)).thenAnswer(inv->{
            if(calls.incrementAndGet()==1) { entered.countDown(); if(!release.await(10,TimeUnit.SECONDS)) throw new AssertionError("release timeout"); }
            return true;
        });
        when(documentVault.read("stratus:stage",key,1L)).thenReturn(PhotoIngestionTest.fixture("still.png"));
        when(documentScanner.scan(any())).thenReturn(DocumentScanner.Result.CLEAN);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var stale=pool.submit(()->documents.reconcileUploads());
            assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();
            db.update("update shop_documents set upload_deadline=now()-interval '1 second' where id=?",id);
            documents.reconcileUploads(); release.countDown(); stale.get(10,TimeUnit.SECONDS);
            assertThat(db.queryForObject("select scan_state from shop_documents where id=?",String.class,id)).isEqualTo("CLEAN");
            assertThat(db.queryForObject("select count(*) from document_verification_events where document_id=? and action='UPLOAD_RECONCILED_CLEAN'",Integer.class,id)).isEqualTo(1);
        } finally { release.countDown(); pool.shutdownNow(); pool.awaitTermination(10,TimeUnit.SECONDS); }
    }

    @Test void revocationDuringReconciliationPreventsRecoveredPublication() throws Exception {
        UUID id=UUID.randomUUID(); String key="gg_doc_"+id+".bin";
        db.update("insert into shop_documents(id,shop_id,category,storage_key,document_type,storage_provider,verification_status,upload_state,upload_claim,upload_deadline) values(?,?,?,?,?,'stratus:stage','QUARANTINE','UNCERTAIN',?,now()-interval '1 second')",
            id,shop,"OTHER",key,"image/png",UUID.randomUUID());
        when(documentVault.reconciliationEnabled()).thenReturn(true);
        when(documentVault.reconciliationProvider()).thenReturn("stratus:stage");
        when(documentVault.enabled()).thenReturn(true);
        var entered=new CountDownLatch(1); var release=new CountDownLatch(1);
        when(documentVault.exists("stratus:stage",key,1L)).thenAnswer(inv->{
            entered.countDown(); if(!release.await(10,TimeUnit.SECONDS)) throw new AssertionError("release timeout"); return true;
        });
        when(documentVault.read("stratus:stage",key,1L)).thenReturn(PhotoIngestionTest.fixture("still.png"));
        when(documentScanner.scan(any())).thenReturn(DocumentScanner.Result.CLEAN);
        var pool=Executors.newSingleThreadExecutor();
        try {
            var worker=pool.submit(()->documents.reconcileUploads());
            assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();
            login(owner); documents.revoke(shop,id);
            release.countDown(); worker.get(10,TimeUnit.SECONDS);
            var row=db.queryForMap("select verification_status,scan_state,upload_state,purge_state from shop_documents where id=?",id);
            assertThat(row.get("verification_status")).isEqualTo("REVOKED");
            assertThat(row.get("scan_state")).isEqualTo("PENDING");
            assertThat(row.get("purge_state")).isEqualTo("PENDING");
        } finally { release.countDown(); pool.shutdownNow(); pool.awaitTermination(10,TimeUnit.SECONDS); }
    }

    @Test void documentPurgeLeaseRecovery() throws Exception {
        var input = new org.springframework.mock.web.MockHttpServletRequest();
        input.setContentType("image/png");
        input.setContent(PhotoIngestionTest.fixture("still.png"));

        when(documentVault.provider()).thenReturn("mock");
        when(documentVault.put(any(),any())).thenReturn(3L);
        when(documentScanner.scan(any()))
            .thenReturn(DocumentScanner.Result.CLEAN);

        login(owner);
        var receipt = documents.upload(
            shop,com.gullygroom.shop.DocumentCategory.OTHER,
            null,input);

        UUID id = receipt.id();
        isolateDocumentPurgeFixture(id);
        documents.revoke(shop,id);

        String key = db.queryForObject(
            "select storage_key from shop_documents where id=?",
            String.class,id);

        UUID oldClaim = UUID.randomUUID();

        db.update("""
            update shop_documents
            set purge_claim=?,
                purge_after=now()-interval '1 second'
            where id=?
            """,oldClaim,id);

        when(documentVault.purgeEnabled()).thenReturn(true);

        when(documentVault.exists("mock",key,3L))
            .thenThrow(new ServiceUnavailableException(
                "Synthetic provider failure"));

        documents.purgeDocuments();

        var pending = db.queryForMap("""
            select purge_state,purge_attempts,purge_claim
            from shop_documents where id=?
            """,id);

        assertThat(pending.get("purge_state"))
            .isEqualTo("PENDING");
        assertThat(((Number)pending.get("purge_attempts")).intValue())
            .isEqualTo(1);
        assertThat(pending.get("purge_claim")).isNull();

        db.update("""
            update shop_documents
            set purge_after=now()-interval '1 second'
            where id=?
            """,id);

        doReturn(false).when(documentVault)
            .exists("mock",key,3L);

        documents.purgeDocuments();

        assertThat(db.queryForObject("""
            select purge_state from shop_documents where id=?
            """,String.class,id)).isEqualTo("DELETED");

        assertThat(db.queryForObject("""
            select purge_attempts from shop_documents where id=?
            """,Integer.class,id)).isEqualTo(2);
    }

    @Test void completedDocumentIsNotReclaimedByUploadReconciliation() throws Exception {
        var input=new org.springframework.mock.web.MockHttpServletRequest();
        input.setContentType("image/png"); input.setContent(PhotoIngestionTest.fixture("still.png"));
        when(documentVault.provider()).thenReturn("mock");
        when(documentVault.put(any(),any())).thenReturn(3L);
        when(documentScanner.scan(any())).thenReturn(DocumentScanner.Result.CLEAN);
        login(owner);
        UUID id=documents.upload(shop,com.gullygroom.shop.DocumentCategory.OTHER,null,input).id();
        isolateDocumentPurgeFixture(id);
        when(documentVault.reconciliationEnabled()).thenReturn(true);
        when(documentVault.reconciliationProvider()).thenReturn("mock");
        var before=db.queryForMap("select upload_state,scan_state,upload_claim from shop_documents where id=?",id);
        documents.reconcileUploads();
        assertThat(db.queryForMap("select upload_state,scan_state,upload_claim from shop_documents where id=?",id)).isEqualTo(before);
        verify(documentVault,never()).exists(anyString(),anyString(),anyLong());
    }

    @Test void activeUploadWithValidLeaseIsNotReclaimed() throws Exception {
        var input=new org.springframework.mock.web.MockHttpServletRequest();
        input.setContentType("image/png"); input.setContent(PhotoIngestionTest.fixture("still.png"));
        when(documentVault.provider()).thenReturn("mock");
        when(documentVault.put(any(),any())).thenReturn(3L);
        when(documentScanner.scan(any())).thenReturn(DocumentScanner.Result.CLEAN);
        login(owner);
        UUID id=documents.upload(shop,com.gullygroom.shop.DocumentCategory.OTHER,null,input).id();
        UUID claim=UUID.randomUUID();
        db.update("update shop_documents set upload_state='ACTIVE',upload_claim=?,upload_deadline=now()+interval '5 minutes' where id=?",claim,id);
        when(documentVault.reconciliationEnabled()).thenReturn(true);
        when(documentVault.reconciliationProvider()).thenReturn("mock");
        documents.reconcileUploads();
        assertThat(db.queryForObject("select upload_claim from shop_documents where id=?",UUID.class,id)).isEqualTo(claim);
        verify(documentVault,never()).exists(anyString(),anyString(),anyLong());
    }

    @Test void submittedAuditFailureRollsBackDocumentCreation() throws Exception {
        var input=new org.springframework.mock.web.MockHttpServletRequest();
        input.setContentType("image/png"); input.setContent(PhotoIngestionTest.fixture("still.png"));
        when(documentVault.provider()).thenReturn("mock");
        login(owner);
        int before=db.queryForObject("select count(*) from shop_documents where shop_id=?",Integer.class,shop);
        String function="gg_fail_document_audit_test";
        String trigger="gg_fail_document_audit_trigger_test";
        db.execute("drop trigger if exists "+trigger+" on document_verification_events");
        db.execute("drop function if exists "+function+"()");
        db.execute("create function "+function+"() returns trigger language plpgsql as $$ begin if NEW.action='SUBMITTED' then raise exception 'synthetic audit failure'; end if; return NEW; end $$");
        db.execute("create trigger "+trigger+" before insert on document_verification_events for each row execute function "+function+"()");
        try {
            assertThatThrownBy(()->documents.upload(shop,com.gullygroom.shop.DocumentCategory.OTHER,null,input)).isInstanceOf(RuntimeException.class);
            assertThat(db.queryForObject("select count(*) from shop_documents where shop_id=?",Integer.class,shop)).isEqualTo(before);
            verify(documentVault,never()).put(any(),any());
        } finally {
            db.execute("drop trigger if exists "+trigger+" on document_verification_events");
            db.execute("drop function if exists "+function+"()");
        }
    }

@Test void privateDocumentLifecycle() throws Exception {
        var input=new org.springframework.mock.web.MockHttpServletRequest();
        byte[] png=PhotoIngestionTest.fixture("still.png");
        input.setContentType("image/png");
        var kind=com.gullygroom.shop.DocumentCategory.OTHER;
        when(documentVault.provider()).thenReturn("mock");
        when(documentVault.put(any(),any())).thenReturn(1L);
        when(documentVault.read(anyString(),any(),anyLong())).thenReturn(png);
        when(documentScanner.scan(any())).thenReturn(DocumentScanner.Result.CLEAN);
        login(owner);
        input.setContent(png);
        var first=documents.upload(shop,kind,null,input);
        assertThat(first.status()).isEqualTo("PENDING");
        assertThat(documents.download("owner",shop,first.id()).getHeaders().getCacheControl()).contains("no-store","private");
        long admin=user(slug+"admin@example.org","ADMIN");
        for(long denied:List.of(customer,user(slug+"other@example.org","OWNER"),user(slug+"buyer@example.org","CUSTOMER"),admin)) {
            login(denied);
            for(String scope:List.of("admin","owner"))
                assertThatThrownBy(()->documents.download(scope,shop,first.id())).isInstanceOf(AccessDeniedException.class);
        }
        db.update("insert into document_verification_reviewers(user_id) values(?)",admin);
        documents.decide(shop,first.id(),VerificationDocuments.Decision.APPROVED);
        assertThat(documents.download("admin",shop,first.id()).getBody()).isEqualTo(png);
        assertThatThrownBy(()->documents.decide(shop,first.id(),VerificationDocuments.Decision.REJECTED))
            .isInstanceOf(ConflictException.class);
        for(var outcome:List.of(DocumentScanner.Result.UNAVAILABLE,DocumentScanner.Result.INFECTED,DocumentScanner.Result.FAILED)) {
            login(owner);
            when(documentScanner.scan(any())).thenReturn(outcome);
            input.setContent(png);
            var blocked=documents.upload(shop,kind,first.id(),input);
            assertThat(blocked.status()).isEqualTo("QUARANTINE");
            assertThatThrownBy(()->documents.download("owner",shop,blocked.id())).isInstanceOf(ResourceNotFoundException.class);
            login(admin);
            assertThatThrownBy(()->documents.decide(shop,blocked.id(),VerificationDocuments.Decision.APPROVED))
                .isInstanceOf(ConflictException.class);
        }
        login(owner);
        when(documentScanner.scan(any())).thenReturn(DocumentScanner.Result.CLEAN);
        input.setContent(png);
        var next=documents.upload(shop,kind,first.id(),input);
        assertThatThrownBy(()->documents.download("owner",shop,first.id())).isInstanceOf(ResourceNotFoundException.class);
        documents.revoke(shop,next.id());
        assertThatThrownBy(()->documents.download("owner",shop,next.id())).isInstanceOf(ResourceNotFoundException.class);
        assertThat(db.queryForObject("select purge_state from shop_documents where id=?",String.class,next.id())).isEqualTo("PENDING");
        assertThat(db.queryForList("select action from document_verification_events where document_id=?",String.class,first.id()))
            .contains("SUBMITTED","SCAN_CLEAN","APPROVED","DOWNLOAD","REPLACED");
        assertThatThrownBy(()->documents.validate("application/pdf",png)).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(()->documents.validate("image/jpeg",png)).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(()->documents.validate("application/octet-stream",png)).isInstanceOf(BusinessRuleException.class);
    }

    @MockitoBean MediaProvider storage;

    @MockitoBean PhotoIngestion processor;
    private MediaLibrary.Item finish(UUID id) {
        return media.finish(id,java.io.InputStream.nullInputStream());
    }

    private void mockMedia() {
        when(processor.sanitize(any(),anyInt(),anyInt(),anyLong())).thenReturn(new byte[]{1});
        when(storage.enabled()).thenReturn(true);
        when(storage.deliveryEnabled()).thenReturn(true);
        when(storage.cleanupEnabled()).thenReturn(true);
        when(storage.name()).thenReturn("mock");
        when(storage.upload(any(),any())).thenAnswer(call -> new MediaProvider.Verified(
            call.getArgument(0),"jpg",800,600,34000,1));
        when(storage.delivery(any(),anyLong(),any(),org.mockito.ArgumentMatchers.anyInt(),org.mockito.ArgumentMatchers.anyInt()))
            .thenReturn(new MediaLibrary.Delivery(1,640,480,java.util.Map.of(640,"https://fixture.invalid/640"),"https://fixture.invalid/640"));
    }

    private MediaLibrary.Ticket ticket(MediaLibrary.Target target) {
        return media.authorize(target,34000,"jpg",null);
    }

    private static MediaLibrary.Item publicPhoto(MediaLibrary.Item item) {
        return new MediaLibrary.Item(item.id(),item.kind(),0,item.width(),item.height(),item.sources(),item.delivery());
    }

    @Test
    void anonymousMediaDoesNotReserveOrConsumeUpload() throws Exception {
        mockMedia();
        var grant = ticket(new MediaLibrary.Target(MediaLibrary.Kind.COVER, shop, shop));
        clear();
        var csrf = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf();
        mvc.perform(post("/api/v1/media").with(csrf).contentType("application/json").content("""
            {"kind":"COVER","shop":%d,"target":%d,"bytes":90,"format":"png"}
            """.formatted(shop,shop))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/media/{id}/finish", grant.id()).with(csrf)
            .contentType("application/octet-stream").content(new byte[]{1})).andExpect(status().isUnauthorized());
        assertThat(db.queryForObject("select count(*) from media_assets where shop=?",Integer.class,shop)).isOne();
        assertThat(db.queryForObject("select inspections from media_assets where id=?",Integer.class,grant.id())).isZero();
        verify(storage, never()).upload(any(),any());
    }

    @Test
    void verificationMetadataIsNotMedia() throws Exception {
        mockMedia();
        UUID document = UUID.randomUUID();
        String storageKey = "private/" + UUID.randomUUID();
        db.update("insert into shop_documents(id,shop_id,category,storage_key) values(?,?,'OWNER_IDENTITY',?)",
            document, shop, storageKey);
        db.update("insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code) values(?,'Road','Town',?,'Test','482001')",
            shop, slug);
        clear();
        String path = "/api/v1/shops/" + slug;
        for (String url : List.of("/api/v1/shops?city=" + slug, path, path + "/media")) {
            String response = mvc.perform(get(url)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
            if (!url.endsWith("/media")) assertThat(response).contains(slug);
            assertThat(response).doesNotContain(storageKey, document.toString(), "OWNER_IDENTITY");
        }
        long otherCustomer = user(slug + "-other@example.invalid", "CUSTOMER");
        createSalonFixture();
        for (long actor : List.of(otherCustomer, owner)) {
            login(actor);
            assertThatThrownBy(() -> media.avatar(document)).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> media.remove(document)).isInstanceOf(ResourceNotFoundException.class);
        }
        verify(storage, never()).avatar(any(), anyLong());
        verify(storage, never()).delete(any());
        assertThat(db.queryForObject("select storage_key from shop_documents where id=?", String.class, document))
            .isEqualTo(storageKey);
    }

    @Test
    void mediaGalleryIsScopedAndOrdered() {
        mockMedia();
        var gallery=new MediaLibrary.Target(MediaLibrary.Kind.GALLERY,shop,shop);
        var first=ticket(gallery);
        var one=finish(first.id());
        assertThat(finish(first.id())).isEqualTo(one);
        verify(storage,times(1)).upload(any(),any());
        var two=finish(ticket(gallery).id());
        media.order(gallery,List.of(two.id(),one.id()));
        assertThat(media.list(gallery).items()).containsExactly(two,one);
        assertThat(media.directory(slug)).containsExactly(publicPhoto(two),publicPhoto(one));
        assertThatThrownBy(()->media.order(gallery,List.of(one.id(),one.id()))).isInstanceOf(ConflictException.class);
        login(user(slug+"other@example.org","OWNER"));
        assertThatThrownBy(()->ticket(gallery)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(()->media.remove(one.id())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(()->finish(two.id())).isInstanceOf(ResourceNotFoundException.class);
        login(owner);
        media.remove(two.id());
        assertThat(media.directory(slug)).containsExactly(publicPhoto(one));
    }

    @Test
    void mediaReplacementPreservesOldUntilVerifiedAndRetriesDeletion() {
        mockMedia();
        var cover=new MediaLibrary.Target(MediaLibrary.Kind.COVER,shop,shop);
        var old=finish(ticket(cover).id());
        var next=media.authorize(cover,12000,"png",old.id());
        doThrow(new ServiceUnavailableException("offline")).doAnswer(call->
            new MediaProvider.Verified(call.getArgument(0),"png",640,480,12000,2)).when(storage).upload(any(),any());
        assertThatThrownBy(()->finish(next.id())).isInstanceOf(ServiceUnavailableException.class);
        assertThat(media.directory(slug)).containsExactly(publicPhoto(old));
        assertThatThrownBy(()->finish(next.id())).isInstanceOf(ConflictException.class);
        var replacement=finish(media.authorize(cover,12000,"png",old.id()).id());
        assertThat(media.directory(slug)).containsExactly(publicPhoto(replacement));
        String key="gg_"+old.id();
        doThrow(new ServiceUnavailableException("offline")).doNothing().when(storage).delete(key);
        for (String state : List.of("DELETING","DELETED")) {
            db.update("update media_assets set retry_at=now() where id=?",old.id());
            media.clean();
            assertThat(db.queryForObject("select state from media_assets where id=?",String.class,old.id())).isEqualTo(state);
        }
        verify(storage,times(2)).delete(key);
    }

    @Test
    void mediaRejectsUntrustedOrExpiredUploads() {
        var gallery=new MediaLibrary.Target(MediaLibrary.Kind.GALLERY,shop,shop);
        assertThatThrownBy(()->ticket(gallery)).isInstanceOf(ServiceUnavailableException.class);
        mockMedia();
        assertThatThrownBy(()->media.authorize(gallery,1,"svg",null)).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(()->media.authorize(gallery,media.maxBytes+1,"jpg",null)).isInstanceOf(BusinessRuleException.class);
        var expired=ticket(gallery);
        db.update("update media_assets set expires=now()-interval '15 minutes' where id=?",expired.id());
        assertThatThrownBy(()->finish(expired.id())).isInstanceOf(ConflictException.class);
        media.clean();
        verify(storage).delete("gg_"+expired.id());
        for(String bad:List.of("wrong","svg","huge","bomb")) {
            var t=ticket(gallery);
            doReturn(new MediaProvider.Verified(bad.equals("wrong")?"other":"gg_"+t.id(),
                bad.equals("svg")?"svg":"png",5000,bad.equals("bomb")?5000:200,bad.equals("huge")?media.maxBytes+1:500,1))
                .when(storage).upload(eq("gg_"+t.id()),any());
            assertThatThrownBy(()->finish(t.id())).isInstanceOf(BusinessRuleException.class);
        }
        assertThat(media.directory(slug)).isEmpty();
    }

    @Test
    void mediaStaffServiceAndPrivateAvatar() {
        mockMedia();
        var treatment=new MediaLibrary.Target(MediaLibrary.Kind.SERVICE,shop,service());
        var serviceImage=finish(ticket(treatment).id());
        db.update("update shop_staff set user_id=? where id=?",customer,staff);
        login(customer);
        var profile=new MediaLibrary.Target(MediaLibrary.Kind.BARBER,shop,staff);
        var portfolio=new MediaLibrary.Target(MediaLibrary.Kind.PORTFOLIO,shop,staff);
        finish(ticket(profile).id());
        finish(ticket(portfolio).id());
        assertThatThrownBy(()->ticket(treatment)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(()->ticket(new MediaLibrary.Target(MediaLibrary.Kind.BARBER,shop,staff+1))).isInstanceOf(AccessDeniedException.class);
        assertThat(media.directory(slug)).hasSize(3).contains(serviceImage);
        long buyer=user(slug+"avatar@example.org","CUSTOMER");
        login(buyer);
        var avatar=finish(ticket(new MediaLibrary.Target(MediaLibrary.Kind.AVATAR,null,buyer)).id());
        assertThat(avatar.sources()).isEmpty();
        assertThat(media.directory(slug)).doesNotContain(avatar);
        when(storage.avatar(any(),anyLong())).thenReturn(new byte[]{1});
        assertThat(media.avatar(avatar.id())).containsExactly(1);
        login(owner);
        assertThatThrownBy(()->media.avatar(avatar.id())).isInstanceOf(ResourceNotFoundException.class);
        catalog.archive(shop,treatment.target(),0);
        media.clean();
        assertThat(media.directory(slug)).doesNotContain(serviceImage);
        assertThat(db.queryForObject("select state from media_assets where id=?",String.class,serviceImage.id())).isEqualTo("DELETING");
    }

    @Test
    void mediaQuotasAndRate() {
        mockMedia();
        var gallery=new MediaLibrary.Target(MediaLibrary.Kind.GALLERY,shop,shop);
        for(int i=0;i<media.galleryLimit;i++) finish(ticket(gallery).id());
        assertThatThrownBy(()->ticket(gallery)).isInstanceOf(ConflictException.class);
        for(int i=media.galleryLimit;i<media.grants;i++)
            media.remove(ticket(new MediaLibrary.Target(MediaLibrary.Kind.COVER,shop,shop)).id());
        assertThatThrownBy(()->ticket(gallery)).isInstanceOf(RateLimitExceededException.class);
    }

    @Autowired com.gullygroom.shop.ShopPublicService directoryService;
    @Autowired Reputation reputation;
    @Autowired ReviewService reviews;
    @Autowired ReviewDiscussion discussion;
    @Autowired Retention retention;

    private UUID completeLinkedReviewVisit() throws Exception {
        var id = ordered().id();
        db.update("update shop_staff set user_id=? where id=?",customer,staff);
        var mapper = new tools.jackson.databind.ObjectMapper();
        var bytes = mapper.writeValueAsBytes(Map.of("event","payment.captured","payload",
            Map.of("payment",Map.of("entity",payment("captured",500)))));
        payments.webhook(bytes,sign(bytes));
        var salon = ReviewService.Subject.SALON;
        var input = mapper.valueToTree(Map.of("rating",5,"text","Excellent"));
        assertThatThrownBy(()->reviews.publish(id,salon,input)).isInstanceOf(ResourceNotFoundException.class);
        var actions = new VisitActions(new SalonAccess(db),allocator,Clock.fixed(bookingTime(),ZoneOffset.UTC),payments,new CancellationPolicyService(db),new FinancialLedger(db),checkinOtp,referrals,offers,salonReferrals);
        login(owner);
        String checkinCode=issueCheckinCode(id);
        new TransactionTemplate(transactions).executeWithoutResult(tx->actions.apply(id,"checkin",new Visits.Decision("checkin",null,checkinCode),10));
        for(String action : List.of("start","finish"))
            new TransactionTemplate(transactions).executeWithoutResult(tx->actions.apply(id,action,null,10));
        assertThat(state(id)).isEqualTo("DONE");
        assertThat(db.queryForObject("select count(*) from financial_journals where event_key=?",Integer.class,"earned:pay_"+shop)).isOne();
        assertThat(db.queryForObject("select coalesce(sum(e.amount_paise),0)::bigint from financial_entries e join financial_journals j on j.id=e.journal_id where j.event_key=? and e.account='COMMISSION_REVENUE' and e.side='CR'",Long.class,"earned:pay_"+shop)).isEqualTo(500L);
        return id;
    }

    private long visitCustomer(UUID id) {
        return db.queryForObject("select customer from gg_visits where id=?",Long.class,id);
    }

    private void attest(UUID id) {
        login(customer);
        reviews.confirm(id, ReviewService.Confirmation.PERFORMED);
        login(visitCustomer(id));
        reviews.confirm(id, ReviewService.Confirmation.RECEIVED);
    }

    @Test
    void reviewProofAndConsumption() throws Exception {
        UUID id = completeLinkedReviewVisit();
        long buyer = visitCustomer(id);
        var input = new tools.jackson.databind.ObjectMapper().valueToTree(Map.of("rating",5,"text","Excellent"));
        var salon = ReviewService.Subject.SALON;
        var barber = ReviewService.Subject.BARBER;
        assertThatThrownBy(()->reviews.confirm(id,ReviewService.Confirmation.PERFORMED))
            .isInstanceOf(ResourceNotFoundException.class);
        login(buyer);
        assertThat(inbox.page(0).toString()).contains("review=false","rebook=false");
        retention.consent(Retention.Kind.REVIEW,true);
        retention.consent(Retention.Kind.REBOOK,true);
        reviews.confirm(id,ReviewService.Confirmation.RECEIVED);
        assertThat(db.queryForObject("select kind from retention_jobs where visit=?",String.class,id)).isEqualTo("REVIEW");
        retention.dispatch();
        assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and event='REVIEW'",Integer.class,id)).isOne();
        login(customer);
        reviews.confirm(id,ReviewService.Confirmation.PERFORMED);
        login(user(slug+"otherbuyer@example.invalid","CUSTOMER"));
        assertThatThrownBy(()->reviews.publish(id,salon,input)).isInstanceOf(ResourceNotFoundException.class);
        login(buyer);
        retention.dispatch();
        retention.dispatch();
        assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and event='REVIEW' and delivery='SKIPPED' and not obsolete",Integer.class,id)).isOne();
        retention.consent(Retention.Kind.REVIEW,false);
        assertThat(inbox.page(0).toString()).contains("review=false","rebook=true","reminders=true").doesNotContain("Review your visit");
        db.update("insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code) values(?,'Road','Town','Test','Test','482001')",shop);
        var first = reviews.publish(id,barber,input);
        var writers=Executors.newFixedThreadPool(2);
        UUID second;
        try {
            var barrier=new CyclicBarrier(2);
            Callable<UUID> publish=()->{
                login(buyer);
                barrier.await(10,TimeUnit.SECONDS);
                try { return reviews.publish(id,salon,input); }
                catch(ConflictException consumed) { return null; }
                finally { clear(); }
            };
            var winners=new ArrayList<UUID>();
            for(var future:writers.invokeAll(List.of(publish,publish))) {
                var saved=future.get();
                if(saved!=null) winners.add(saved);
            }
            assertThat(winners).hasSize(1);
            second=winners.getFirst();
        } finally {writers.shutdownNow();}
        assertThat(directoryService.listPublicShops("Test",null,null,null,null,4,false,0,10).toString()).contains(slug,"votes=1");
        assertThat(directoryService.listPublicShops("Test",null,null,null,null,0,true,0,10).toString()).doesNotContain(slug);
        mockMedia();
        var target=new MediaLibrary.Target(MediaLibrary.Kind.REVIEW,shop,db.queryForObject(
            "select media_target from visit_reviews where id=?",Long.class,second));
        var photo=finish(ticket(target).id());
        assertThat(photo.sources()).isEmpty();
        finish(ticket(target).id());
        finish(ticket(target).id());
        assertThatThrownBy(()->ticket(target)).isInstanceOf(ConflictException.class);
        assertThat(media.directory(slug)).isEmpty();
        when(storage.avatar(any(),anyLong())).thenReturn(new byte[]{42});
        assertThat(media.publishedPhoto(photo.id(),slug)).containsExactly(42);
        login(owner);
        assertThatThrownBy(()->media.list(target)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        login(buyer);
        var publicReviews = new PublicReviews(db);
        assertThat(publicReviews.list(slug,0).toString()).contains("Excellent","count=1").doesNotContain(id.toString(),"full_name");
        assertThat(reviews.status(id)).containsEntry("received",true).containsEntry("performed",true);
        assertThat(publicReviews.list(slug,0,PublicReviews.Order.HIGHEST,staff).toString()).contains("count=1","Excellent").doesNotContain("recipient");
        assertThat(PublicReviews.display("First Last")).isEqualTo("First L.");
        assertThat(PublicReviews.display("person@example.invalid")).isEqualTo("Customer");
        reviews.edit(first,0,input);
        assertThatThrownBy(()->reviews.edit(first,0,input)).isInstanceOf(ConflictException.class);
        db.update("update visit_reviews set published=now()-interval '48 hours' where id=?",first);
        assertThatThrownBy(()->reviews.edit(first,1,input)).isInstanceOf(ConflictException.class);
        login(user(slug+"otherowner@example.invalid","OWNER"));
        var message=new ReviewDiscussion.Message("Thanks",0);
        assertThatThrownBy(()->discussion.reply(second,message)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        login(owner);
        assertThat(reputation.report(shop,7,null,null).toString()).contains("awaiting=1","retention=[]","votes=1").doesNotContain("recipient");
        assertThatThrownBy(()->reputation.report(shop,7,LocalDate.now().minusDays(365),LocalDate.now())).isInstanceOf(BusinessRuleException.class);
        login(customer);
        assertThat(reputation.report(null,90,null,null).toString()).contains("votes=1","Excellent").doesNotContain("retention");
        assertThatThrownBy(()->reputation.report(shop,30,null,null)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        login(owner);
        discussion.reply(second,message);
        assertThat(discussion.owner(shop,0).toString()).contains("Thanks");
        discussion.report(second,ReviewDiscussion.Reason.SPAM);
        assertThatThrownBy(()->media.evidence(second,photo.id())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(()->discussion.report(second,ReviewDiscussion.Reason.SPAM)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(()->discussion.queue(0)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        login(buyer);
        reviews.edit(second,1,input);
        assertThat(publicReviews.list(slug,0).toString()).contains("Thanks","edited=true");
        long admin=user(slug+"admin@example.invalid","ADMIN");
        login(admin);
        assertThat(discussion.queue(0).toString()).contains("SPAM",photo.id().toString());
        assertThat(media.evidence(second,photo.id())).containsExactly(42);
        assertThatThrownBy(()->media.evidence(first,photo.id())).isInstanceOf(ResourceNotFoundException.class);
        var moderators=Executors.newFixedThreadPool(2);
        try {
            var barrier=new CyclicBarrier(2);
            Callable<Boolean> hide=()->{
                login(admin);
                barrier.await(10,TimeUnit.SECONDS);
                try {
                    discussion.decide(second,new ReviewDiscussion.Decision(ReviewDiscussion.Action.HIDE,ReviewDiscussion.Reason.SPAM,2));
                    return true;
                } catch(ConflictException stale) { return false; }
                finally { clear(); }
            };
            var results=moderators.invokeAll(List.of(hide,hide));
            assertThat(List.of(results.get(0).get(),results.get(1).get())).containsExactlyInAnyOrder(true,false);
            assertThat(db.queryForObject("select count(*) from review_history where review=? and action='HIDE'",Integer.class,second)).isOne();
        } finally {moderators.shutdownNow();}
        assertThatThrownBy(()->media.publishedPhoto(photo.id(),slug)).isInstanceOf(ResourceNotFoundException.class);
        login(buyer);
        var appeal=new ReviewDiscussion.Message("Please reconsider",3);
        discussion.appeal(second,appeal);
        assertThatThrownBy(()->discussion.appeal(second,appeal)).isInstanceOf(ConflictException.class);
        login(admin);
        discussion.decide(second,new ReviewDiscussion.Decision(ReviewDiscussion.Action.ACCEPT_APPEAL,ReviewDiscussion.Reason.VERIFIED,4));
        assertThat(publicReviews.list(slug,0).toString()).contains("count=0");
        discussion.decide(second,new ReviewDiscussion.Decision(ReviewDiscussion.Action.RESTORE,ReviewDiscussion.Reason.VERIFIED,5));
        assertThat(publicReviews.list(slug,0).toString()).contains("count=1");
        assertThatThrownBy(()->media.evidence(second,photo.id())).isInstanceOf(ResourceNotFoundException.class);
        login(buyer);
        reviews.delete(second,6);
        assertThat(db.queryForObject("select count(*) from review_replies where review=?",Integer.class,second)).isZero();
        assertThatThrownBy(()->media.publishedPhoto(photo.id(),slug)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(db.queryForObject("select count(*) from media_assets where actor=? and state='DELETING'",Integer.class,buyer)).isEqualTo(3);
        assertThat(publicReviews.list(slug,0).toString()).contains("count=0").doesNotContain("Excellent");
        assertThat(db.queryForObject("select rating is null and body is null from visit_reviews where id=?",Boolean.class,second)).isTrue();
        assertThatThrownBy(()->reviews.publish(id,salon,input)).isInstanceOf(ConflictException.class);
        db.update("update review_receipts set completed=now()-interval '720 hours' where visit=?",id);
        db.update("update retention_jobs set due=now() where visit=? and kind='REBOOK'",id);
        retention.dispatch();
        assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and event='REBOOK' and delivery='SKIPPED'",Integer.class,id)).isOne();
        assertThatThrownBy(()->reviews.confirm(id,ReviewService.Confirmation.RECEIVED)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void reviewStrictRatingAndUnicode() {
        var mapper = new tools.jackson.databind.ObjectMapper();
        for(Object rating : List.of(0,6,2.5,"3",true))
            assertThatThrownBy(()->ReviewService.Content.parse(mapper.valueToTree(Map.of("rating",rating))))
                .isInstanceOf(BusinessRuleException.class);
        String symbol = Character.toString(0x1f600);
        var valid = mapper.valueToTree(Map.of("rating",1,"text",symbol.repeat(500)));
        assertThat(ReviewService.Content.parse(valid).text()).isEqualTo(symbol.repeat(500));
        assertThatThrownBy(()->ReviewService.Content.parse(mapper.valueToTree(Map.of("rating",1,"text",symbol.repeat(501)))))
            .isInstanceOf(BusinessRuleException.class);
    }

    @Autowired Favourites favourites;

    @Test
    void favouritesAreScopedAndRemovableWhenClosed() throws Exception {
        prepare();
        assertThatThrownBy(()->favourites.save(slug,null)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        long buyer=user(slug+"saved@example.invalid","CUSTOMER");
        login(buyer);
        var pool=Executors.newFixedThreadPool(2);
        try {
            Callable<Object> save=()->{login(buyer); return favourites.save(slug,null);};
            for(var result:pool.invokeAll(List.of(save,save))) result.get(10,TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        favourites.save(slug,staff);
        favourites.save(slug,staff);
        assertThat(db.queryForObject("select count(*) from customer_favourites where customer=?",Integer.class,buyer)).isEqualTo(2);
        assertThat(favourites.page(0).toString()).contains("available=true");
        login(user(slug+"different@example.invalid","CUSTOMER"));
        favourites.remove(slug,null);
        assertThat(favourites.page(0).toString()).contains("rows=[]");
        login(buyer);
        db.update("update shop_staff set bookable=false where id=?",staff);
        assertThat(favourites.page(0).toString()).contains("available=false","available=true");
        db.update("update shops set status='SUSPENDED' where id=?",shop);
        assertThat(favourites.page(0).toString()).doesNotContain("available=true");
        favourites.remove(slug,staff);
        favourites.remove(slug,staff);
        favourites.remove(slug,null);
        assertThat(favourites.page(0).toString()).contains("rows=[]");
    }

    @Test
    void reviewRefundsDoNotOverrideIndependentEligibility() throws Exception {
        UUID visit=completeLinkedReviewVisit();
        attest(visit);
        assertThat(db.queryForObject("select count(*) from retention_jobs where visit=?",Integer.class,visit)).isZero();
        db.update("""
            insert into visit_refunds(payment,visit,amount,status,reason)
            select payment,id,250,'PROCESSED','Local partial refund' from gg_visits where id=?
            """,visit);
        var score=new tools.jackson.databind.ObjectMapper().valueToTree(Map.of("rating",4));
        reviews.publish(visit,ReviewService.Subject.SALON,score);
        db.update("update visit_refunds set amount=500 where visit=?",visit);
        var feed=new PublicReviews(db);
        assertThat(feed.list(slug,0).toString()).contains("count=1","average=4");
        db.update("update review_receipts set restricted=true where visit=?",visit);
        assertThat(feed.list(slug,0).toString()).contains("count=0","average=null");
        assertThatThrownBy(()->reviews.publish(visit,ReviewService.Subject.BARBER,score))
            .isInstanceOf(ResourceNotFoundException.class);
        db.update("update review_receipts set restricted=false where visit=?",visit);
        reviews.publish(visit,ReviewService.Subject.BARBER,score);
        assertThat(feed.list(slug,0,PublicReviews.Order.LOWEST,staff).toString()).contains("count=1");
    }

    @Test
    void reviewNoShowCannotConfirm() throws Exception {
        UUID visit=ordered().id();
        var buyer=visitCustomer(visit);
        db.update("update shop_staff set user_id=? where id=?",customer,staff);
        doReturn(List.of(payment("captured",500))).when(gateway).payments("order_"+shop);
        visits.action(visit,"sync",null);
        login(owner);
        var actions=new VisitActions(new SalonAccess(db),allocator,
            Clock.fixed(bookingTime().plusSeconds(1800),ZoneOffset.UTC),payments,new CancellationPolicyService(db),new FinancialLedger(db),checkinOtp,referrals,offers,salonReferrals);
        new TransactionTemplate(transactions).executeWithoutResult(tx->actions.apply(visit,"noshow",null,10));
        assertThat(state(visit)).isEqualTo("NO_SHOW");
        login(buyer);
        assertThat(reviews.status(visit)).containsEntry("available",false);
        assertThatThrownBy(()->reviews.confirm(visit,ReviewService.Confirmation.RECEIVED))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void reviewDispatchRollbackAndOptOut() throws Exception {
        UUID visit=completeLinkedReviewVisit();
        long buyer=visitCustomer(visit);
        login(buyer);
        retention.consent(Retention.Kind.REVIEW,true);
        retention.consent(Retention.Kind.REBOOK,true);
        var transaction=new TransactionTemplate(transactions);
        transaction.executeWithoutResult(status->{
            attest(visit);
            assertThat(db.queryForObject("select count(*) from retention_jobs where visit=?",Integer.class,visit)).isEqualTo(2);
            status.setRollbackOnly();
        });
        assertThat(db.queryForObject("select count(*) from retention_jobs where visit=?",Integer.class,visit)).isZero();
        transaction.executeWithoutResult(status->{
            attest(visit);
            retention.consent(Retention.Kind.REVIEW,false);
            retention.consent(Retention.Kind.REBOOK,false);
        });
        retention.dispatch();
        assertThat(db.queryForObject("select count(*) from retention_jobs where visit=? and status='SUPPRESSED'",Integer.class,visit)).isEqualTo(2);
        assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and event in ('REBOOK','REVIEW')",Integer.class,visit)).isZero();
    }

    @Test
    void reviewDispatcherSkipsUncommittedOptOut() throws Exception {
        UUID visit=completeLinkedReviewVisit();
        long buyer=visitCustomer(visit);
        login(buyer);
        retention.consent(Retention.Kind.REVIEW,true);
        attest(visit);
        String job="select status from retention_jobs where visit=? and kind='REVIEW'";
        String messages="select count(*) from booking_inbox where visit=? and event='REVIEW'";
        assertThat(db.queryForObject(job,String.class,visit)).isEqualTo("WAITING");
        var worker=Executors.newSingleThreadExecutor();
        try {
            new TransactionTemplate(transactions).executeWithoutResult(status->{
                login(buyer);
                retention.consent(Retention.Kind.REVIEW,false);
                var dispatch=worker.submit(retention::dispatch);
                org.junit.jupiter.api.Assertions.assertDoesNotThrow(()->{dispatch.get(10,TimeUnit.SECONDS);});
                assertThat(db.queryForObject(messages,Integer.class,visit)).isZero();
            });
        } finally {worker.shutdownNow();}
        retention.dispatch();
        assertThat(db.queryForObject(job,String.class,visit)).isEqualTo("SUPPRESSED");
        assertThat(db.queryForObject(messages,Integer.class,visit)).isZero();
    }

    @Test
    void reviewConcurrentDispatchAndOwnerReplies() throws Exception {
        UUID visit=completeLinkedReviewVisit();
        login(visitCustomer(visit));
        retention.consent(Retention.Kind.REVIEW,true);
        attest(visit);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var workers=new CyclicBarrier(2);
            Callable<Boolean> run=()->{
                workers.await(10,TimeUnit.SECONDS);
                retention.dispatch();
                return true;
            };
            for(var future:pool.invokeAll(List.of(run,run))) assertThat(future.get()).isTrue();
            assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and event='REVIEW'",Integer.class,visit)).isOne();
            var score=new tools.jackson.databind.ObjectMapper().valueToTree(Map.of("rating",3));
            UUID review=reviews.publish(visit,ReviewService.Subject.SALON,score);
            var barrier=new CyclicBarrier(2);
            Callable<Boolean> write=()->{
                login(owner);
                try {
                    barrier.await(10,TimeUnit.SECONDS);
                    discussion.reply(review,new ReviewDiscussion.Message("Reply",0));
                    return true;
                } catch(ConflictException stale) {return false;}
                finally {clear();}
            };
            var writes=pool.invokeAll(List.of(write,write));
            assertThat(List.of(writes.get(0).get(),writes.get(1).get())).containsExactlyInAnyOrder(true,false);
            login(customer);
            assertThatThrownBy(()->discussion.reply(review,new ReviewDiscussion.Message("Denied",1)))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
            login(owner);
            discussion.reply(review,new ReviewDiscussion.Message("Edited",1));
            assertThat(discussion.owner(shop,0).toString()).contains("Edited");
            discussion.removeReply(review,2);
            assertThat(discussion.owner(shop,0).toString()).contains("reply=null");
        } finally {pool.shutdownNow();}
    }
    @Test
    void reviewFraudRestriction() throws Exception {
        UUID visit=completeLinkedReviewVisit();
        long buyer=visitCustomer(visit);
        login(buyer);
        retention.consent(Retention.Kind.REVIEW,true);
        retention.consent(Retention.Kind.REBOOK,true);
        attest(visit);
        var score=new tools.jackson.databind.ObjectMapper().createObjectNode().put("rating",5);
        var salon=reviews.publish(visit,ReviewService.Subject.SALON,score);
        reviews.publish(visit,ReviewService.Subject.BARBER,score);
        mockMedia();
        var target=new MediaLibrary.Target(MediaLibrary.Kind.REVIEW,shop,db.queryForObject(
            "select media_target from visit_reviews where id=?",Long.class,salon));
        var photo=finish(ticket(target).id());
        when(storage.avatar(any(),anyLong())).thenReturn(new byte[]{42});
        assertThat(media.publishedPhoto(photo.id(),slug)).containsExactly(42);
        UUID reference=UUID.randomUUID();
        var decision=new ReviewDiscussion.FraudDecision(reference,true);
        login(owner);
        discussion.report(salon,ReviewDiscussion.Reason.FAKE);
        assertThatThrownBy(()->discussion.restrict(visit,decision))
            .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        long admin=user(slug+"fraud@example.invalid","ADMIN");
        login(admin);
        assertThatThrownBy(()->discussion.restrict(visit,new ReviewDiscussion.FraudDecision(reference,false)))
            .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(()->discussion.restrict(visit,new ReviewDiscussion.FraudDecision(null,true)))
            .isInstanceOf(BusinessRuleException.class);
        String votes="select count(*) from eligible_ratings where visit=?";
        assertThat(db.queryForObject(votes,Integer.class,visit)).isEqualTo(2);
        assertThat(db.queryForObject("select count(*) from retention_jobs where visit=? and status='WAITING'",Integer.class,visit)).isEqualTo(2);
        discussion.restrict(visit,decision);
        assertThatThrownBy(()->discussion.restrict(visit,decision)).isInstanceOf(ConflictException.class);
        assertThat(db.queryForObject("select actor from review_fraud_restrictions where visit=? and case_reference=?",
            Long.class,visit,reference)).isEqualTo(admin);
        assertThat(discussion.queue(0).toString()).contains("restricted=true");
        assertThat(db.queryForObject(votes,Integer.class,visit)).isZero();
        assertThatThrownBy(()->media.publishedPhoto(photo.id(),slug)).isInstanceOf(ResourceNotFoundException.class);
        retention.dispatch();
        assertThat(db.queryForObject("select count(*) from retention_jobs where visit=? and status='SUPPRESSED'",Integer.class,visit)).isEqualTo(2);
        assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and event in ('REVIEW','REBOOK')",Integer.class,visit)).isZero();
        login(buyer);
        assertThat(reviews.status(visit).toString()).contains("open=false","editable=false").doesNotContain("editable=true");
        assertThatThrownBy(()->reviews.edit(salon,0,score)).isInstanceOf(ConflictException.class);
        var active=(Map<?,?>) asAdminRestriction(admin,visit);
        var correction=new ReviewDiscussion.Reversal((UUID)active.get("decision"),ReviewDiscussion.Correction.WRONG_VISIT);
        login(owner);
        assertThatThrownBy(()->discussion.reverse(visit,correction))
            .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        login(admin);
        assertThatThrownBy(()->discussion.reverse(visit,new ReviewDiscussion.Reversal(correction.decision(),null)))
            .isInstanceOf(BusinessRuleException.class);
        discussion.decide(salon,new ReviewDiscussion.Decision(ReviewDiscussion.Action.HIDE,ReviewDiscussion.Reason.SPAM,0));
        var barrier=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)) {
            Callable<Boolean> reverse=()->{
                login(admin);
                try {
                    barrier.await(10,TimeUnit.SECONDS);
                    discussion.reverse(visit,correction);
                    return true;
                } catch(ConflictException stale) {return false;}
                finally {clear();}
            };
            var result=pool.invokeAll(List.of(reverse,reverse),20,TimeUnit.SECONDS);
            assertThat(List.of(result.getFirst().get(),result.getLast().get())).containsExactlyInAnyOrder(true,false);
        }
        assertThat(db.queryForObject(votes,Integer.class,visit)).isOne();
        assertThatThrownBy(()->media.publishedPhoto(photo.id(),slug)).isInstanceOf(ResourceNotFoundException.class);
        discussion.decide(salon,new ReviewDiscussion.Decision(ReviewDiscussion.Action.RESTORE,ReviewDiscussion.Reason.VERIFIED,1));
        assertThat(db.queryForObject(votes,Integer.class,visit)).isEqualTo(2);
        assertThat(media.publishedPhoto(photo.id(),slug)).containsExactly(42);
        assertThat(db.queryForObject("select status from retention_jobs where visit=? and kind='REVIEW'",String.class,visit)).isEqualTo("SUPPRESSED");
        assertThat(db.queryForObject("select status from retention_jobs where visit=? and kind='REBOOK'",String.class,visit)).isEqualTo("WAITING");
        discussion.restrict(visit,new ReviewDiscussion.FraudDecision(UUID.randomUUID(),true));
        assertThatThrownBy(()->discussion.reverse(visit,correction)).isInstanceOf(ConflictException.class);
        assertThat(db.queryForObject(votes,Integer.class,visit)).isZero();
        assertThat(db.queryForObject("""
            select count(*) from review_fraud_restrictions where visit=? and actor=? and case_reference=?
            and reversed_by=? and reversed_at is not null and reversal_reason='WRONG_VISIT'
            """,Integer.class,visit,admin,reference,admin)).isOne();
        login(buyer);
        reviews.delete(salon,2);
    }

    private Object asAdminRestriction(long admin,UUID visit) {
        login(admin);
        return discussion.activeRestriction(visit);
    }

    @Test
    void reviewCorrectionPreservesOptOut() throws Exception {
        UUID visit=completeLinkedReviewVisit();
        long buyer=visitCustomer(visit);
        login(buyer);
        retention.consent(Retention.Kind.REVIEW,true);
        retention.consent(Retention.Kind.REBOOK,true);
        attest(visit);
        long admin=user(slug+"correct@example.invalid","ADMIN");
        login(admin);
        var result=(Map<?,?>)discussion.restrict(visit,new ReviewDiscussion.FraudDecision(UUID.randomUUID(),true));
        login(buyer);
        retention.consent(Retention.Kind.REBOOK,false);
        retention.consent(Retention.Kind.REBOOK,true);
        login(admin);
        discussion.reverse(visit,new ReviewDiscussion.Reversal((UUID)result.get("decision"),ReviewDiscussion.Correction.CASE_OVERTURNED));
        retention.dispatch();
        retention.dispatch();
        assertThat(db.queryForObject("select count(*) from booking_inbox where visit=? and event='REVIEW'",Integer.class,visit)).isOne();
        assertThat(db.queryForObject("select status from retention_jobs where visit=? and kind='REBOOK'",String.class,visit)).isEqualTo("SUPPRESSED");
    }

    @Test
    void reviewPagedMembershipAndPerformance() throws Exception {
        UUID visit=completeLinkedReviewVisit();
        attest(visit);
        var score=new tools.jackson.databind.ObjectMapper().createObjectNode().put("rating",5);
        reviews.publish(visit,ReviewService.Subject.SALON,score);
        reviews.publish(visit,ReviewService.Subject.BARBER,score);
        long buyer=visitCustomer(visit);
        favourites.save(slug,null);
        favourites.save(slug,staff);
        new TransactionTemplate(transactions).executeWithoutResult(tx->{
            tx.setRollbackOnly();
            db.update("""
                with added as (
                    insert into shop_staff(shop_id,display_name)
                    select ?, 'Fixture '||n from generate_series(1,1000) n returning id,shop_id
                )
                insert into customer_favourites(customer,shop,staff) select ?,shop_id,id from added
                """,shop,buyer);
            Map<?,?> page=(Map<?,?>)favourites.page(0);
            var rows=(List<?>)page.get("rows");
            assertThat(rows).hasSize(30);
            assertThat(page.get("total")).isEqualTo(1002L);
            assertThat(page.get("more")).isEqualTo(true);
            long cursor=(Long)((Map<?,?>)rows.getLast()).get("id");
            assertThat(favourites.membership(slug,null)).isEqualTo(Map.of("saved",true));
            assertThat(favourites.membership(slug,staff)).isEqualTo(Map.of("saved",true));
            sampleLatency("page",()->favourites.page(cursor));
            sampleLatency("membership",()->favourites.membership(slug,staff));
            login(user(slug+"other-fan@example.invalid","CUSTOMER"));
            assertThat(favourites.membership(slug,staff)).isEqualTo(Map.of("saved",false));
        });
        login(owner);
        sampleLatency("rating",()->db.queryForList("select * from salon_scores where shop=?",shop));
        sampleLatency("reputation",()->reputation.report(shop,7,null,null));
    }

    private void sampleLatency(String label,Runnable query) {
        query.run();
        long[] times=new long[20];
        for(int i=0;i<times.length;i++) {
            long start=System.nanoTime();
            query.run();
            times[i]=System.nanoTime()-start;
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT,"RC latency %s median=%.3f p95=%.3f ms%n",label,
            (times[9]+times[10])/2e6,times[18]/1e6);
    }

    @Test
    void reviewRestrictionSerializesAllWrites() throws Exception {
        UUID visit=completeLinkedReviewVisit();
        long buyer=visitCustomer(visit);
        login(buyer);
        reviews.confirm(visit,ReviewService.Confirmation.RECEIVED);
        var score=new tools.jackson.databind.ObjectMapper().createObjectNode().put("rating",4);
        UUID review=reviews.publish(visit,ReviewService.Subject.SALON,score);
        mockMedia();
        var target=new MediaLibrary.Target(MediaLibrary.Kind.REVIEW,shop,db.queryForObject(
            "select media_target from visit_reviews where id=?",Long.class,review));
        UUID photo=finish(ticket(target).id()).id();
        long admin=user(slug+"race@example.invalid","ADMIN");
        var tx=new TransactionTemplate(transactions);
        try(var executor=Executors.newSingleThreadExecutor()) {
            for(String op:List.of("edit","authorize","order","finish")) {
                login(buyer);
                UUID pending=op.equals("finish")?ticket(target).id():null;
                login(admin);
                var done=new CountDownLatch(1);
                var release=new CountDownLatch(1);
                var incident=executor.submit(()->{
                    login(admin);
                    try {
                        return tx.execute(status->{
                            var result=(Map<?,?>)discussion.restrict(visit,new ReviewDiscussion.FraudDecision(UUID.randomUUID(),true));
                            done.countDown();
                            awaitRelease(release);
                            return (UUID)result.get("decision");
                        });
                    } finally {clear();}
                });
                assertThat(done.await(10,TimeUnit.SECONDS)).isTrue();
                login(buyer);
                var waiter=Executors.newSingleThreadExecutor();
                try {
                    var write=waiter.submit(()->{
                        login(buyer);
                        try {
                            switch(op) {
                                case "edit" -> reviews.edit(review,0,score);
                                case "authorize" -> ticket(target);
                                case "order" -> media.order(target,List.of(photo));
                                case "finish" -> finish(pending);
                            }
                            return false;
                        } catch(ResourceNotFoundException | ConflictException denied) {return true;}
                        finally {clear();}
                    });
                    long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
                    boolean blocked=false;
                    while(!write.isDone() && System.nanoTime()<limit) {
                        blocked=db.queryForObject("""
                            select exists(select from pg_stat_activity where datname=current_database()
                              and wait_event_type='Lock' and query like '%review_receipts%' and cardinality(pg_blocking_pids(pid))>0)
                            """,Boolean.class);
                        if(blocked) break;
                        Thread.sleep(10);
                    }
                    release.countDown();
                    assertThat(blocked).as(op).isTrue();
                    assertThat(write.get(10,TimeUnit.SECONDS)).isTrue();
                } finally {release.countDown();waiter.shutdownNow();}
                login(admin);
                discussion.reverse(visit,new ReviewDiscussion.Reversal(incident.get(10,TimeUnit.SECONDS),ReviewDiscussion.Correction.WRONG_VISIT));
                if(pending!=null) {
                    assertThat(db.update("update media_assets set retry_at=now() where id=? and state='DELETING'",pending)).isOne();
                    media.clean();
                    verify(storage).delete("gg_"+pending);
                }
            }
        }
        login(buyer);
        reviews.edit(review,0,score);
        media.order(target,List.of(photo));
    }

    private static void awaitRelease(CountDownLatch latch) {
        try { if(!latch.await(15,TimeUnit.SECONDS)) throw new AssertionError("Lock release timeout"); }
        catch(InterruptedException e) {Thread.currentThread().interrupt();throw new AssertionError(e);}
    }

    private record ReviewPair(long one,long two,List<MediaLibrary.Target> targets) {}

    private ReviewPair twoCustomerReviews() throws Exception {
        UUID first=completeLinkedReviewVisit();
        long one=visitCustomer(first), two=user(slug+"second@example.invalid","CUSTOMER");
        UUID other=UUID.randomUUID();
        db.update("""
            insert into gg_visits(id,customer,shop,staff,chair,service,starts,finishes,released,price,token,
                notes,state,deadline,payment,actor,source)
            select ?,?,shop,staff,chair,service,starts-interval '7 days',finishes-interval '7 days',
                released-interval '7 days',price,token,notes,'DONE',deadline,?,actor,'ONLINE'
                from gg_visits where id=?
            """,other,two,"test_"+other,first);
        db.update("insert into review_receipts(visit,shop,recipient,performer,completed) values(?,?,?,?,now())",
            other,shop,two,customer);
        mockMedia();
        var targets=new ArrayList<MediaLibrary.Target>();
        for(UUID id:List.of(first,other)) {
            login(visitCustomer(id));
            reviews.confirm(id,ReviewService.Confirmation.RECEIVED);
            UUID review=reviews.publish(id,ReviewService.Subject.SALON,new tools.jackson.databind.ObjectMapper().createObjectNode().put("rating",4));
            targets.add(new MediaLibrary.Target(MediaLibrary.Kind.REVIEW,shop,
                db.queryForObject("select media_target from visit_reviews where id=?",Long.class,review)));
        }
        return new ReviewPair(one,two,targets);
    }

    @Test
    void reviewIndependentReservations() throws Exception {
        var pair=twoCustomerReviews();
        long one=pair.one(), two=pair.two();
        var targets=pair.targets();
        int operational=media.shopLimit, reviewLimit=media.reviewShopLimit;
        try(var pool=Executors.newFixedThreadPool(2)) {
            media.shopLimit=1;
            media.reviewShopLimit=1;
            login(owner);
            var cover=new MediaLibrary.Target(MediaLibrary.Kind.COVER,shop,shop);
            var original=finish(ticket(cover).id());
            var barrier=new CyclicBarrier(2);
            List<Callable<MediaLibrary.Ticket>> claims=new ArrayList<>();
            for(int i:List.of(0,1)) claims.add(()->{
                login(i==0?one:two);
                try {barrier.await(10,TimeUnit.SECONDS);return ticket(targets.get(i));}
                catch(ConflictException full) {return null;}
                finally {clear();}
            });
            var results=pool.invokeAll(claims,20,TimeUnit.SECONDS);
            int winner=results.getFirst().get()!=null?0:1;
            assertThat(results.get(1-winner).get()).isNull();
            var grant=results.get(winner).get();
            assertThat(grant).isNotNull();
            db.update("update media_assets set expires=now()-interval '1 minute' where id=?",grant.id());
            login(winner==0?two:one);
            var target=targets.get(1-winner);
            var photo=finish(ticket(target).id());
            var next=media.authorize(target,200,"jpg",photo.id());
            assertThatThrownBy(()->media.authorize(target,200,"jpg",photo.id())).isInstanceOf(ConflictException.class);
            finish(next.id());
            assertThatThrownBy(()->ticket(target)).isInstanceOf(ConflictException.class);
            login(owner);
            media.remove(original.id());
            finish(ticket(cover).id());
            login(winner==0?one:two);
            assertThatThrownBy(()->finish(grant.id())).isInstanceOf(ConflictException.class);
            media.reviewShopLimit=10;
            for(int i=0;i<3;i++) ticket(targets.get(winner));
            assertThatThrownBy(()->ticket(targets.get(winner))).isInstanceOf(ConflictException.class);
        } finally {media.shopLimit=operational;media.reviewShopLimit=reviewLimit;}
    }

    @Test
    void directoryCoverAndPagination() {
        mockMedia();
        db.update("insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code) values(?,'Road','Town','Test','Test','482001')",shop);
        finish(ticket(new MediaLibrary.Target(MediaLibrary.Kind.COVER,shop,shop)).id());
        assertThat(directoryService.getPublicShopBySlug(slug).cover()).containsKey(640);
        new TransactionTemplate(transactions).executeWithoutResult(tx->{
            tx.setRollbackOnly();
            for(int total:List.of(100,500)) {
                db.update("""
                    with added as (
                      insert into shops(public_id,owner_user_id,name,slug,shop_type,status)
                      select gen_random_uuid(),?,'Studio '||n,?||'-'||n,'GENTS','ACTIVE'
                      from generate_series(1,?) n returning id
                    )
                    insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code)
                    select id,'Road','Town',?,'Test','482001' from added
                    """,owner,slug+total,total,"Batch"+total);
                String pinned=slug+total+"-1";
                assertThat(db.update("""
                    update shop_addresses set latitude=19.076,longitude=72.8777
                    where shop_id=(select id from shops where slug=?)
                    """,pinned)).isOne();
                assertThat(directoryService.listPublicShops("Batch"+total,null,null,null,null,0,true,0,50).totalElements()).isZero();
                db.update("""
                    insert into users(email,password_hash,role,account_status,email_verified)
                    select 'fan-'||shop_id||'-'||n||'@example.invalid','disabled','CUSTOMER','ACTIVE',true
                    from shop_addresses cross join generate_series(1,5) n where city=?
                    ""","Batch"+total);
                db.update("""
                    with staff_users as (
                      insert into users(email,password_hash,role,account_status,email_verified)
                      select 'staff-'||shop_id||'@example.invalid','disabled','STAFF','ACTIVE',true
                      from shop_addresses where city=? returning id,email
                    )
                    insert into shop_staff(shop_id,user_id,display_name)
                    select a.shop_id,u.id,'Barber' from shop_addresses a join staff_users u
                    on u.email='staff-'||a.shop_id||'@example.invalid'
                    ""","Batch"+total);
                db.update("insert into shop_chairs(shop_id,number,name,status) select shop_id,1,'Chair','ACTIVE' from shop_addresses where city=?","Batch"+total);
                db.update("""
                    insert into shop_services(shop_id,name,category,price,duration,buffer,status)
                    select shop_id,'Haircut','HAIR',100,30,0,'ACTIVE' from shop_addresses where city=?
                    ""","Batch"+total);
                db.update("""
                    with completed as (
                        insert into gg_visits(id,customer,shop,staff,chair,service,starts,finishes,released,price,token,
                            notes,state,deadline,payment,actor,source)
                        select gen_random_uuid(),fan.id,a.shop_id,t.id,c.id,x.id,now()-(n*2+1)*interval '1 hour',
                            now()-n*interval '2 hours',now()-n*interval '2 hours',100,500,'','DONE',now(),gen_random_uuid()::text,t.user_id,'ONLINE'
                        from shop_addresses a join shop_staff t using(shop_id) join shop_chairs c using(shop_id)
                        join shop_services x using(shop_id) cross join generate_series(1,5) n
                        join users fan on fan.email='fan-'||a.shop_id||'-'||n||'@example.invalid' where a.city=?
                        returning id,shop,customer,actor,finishes
                    ), receipts as (
                        insert into review_receipts(visit,shop,recipient,performer,completed,received)
                        select id,shop,customer,actor,finishes,now() from completed returning visit
                    )
                    insert into visit_reviews(visit,subject,rating) select visit,'SALON',5 from receipts
                    ""","Batch"+total);
                for(boolean ranked:List.of(false,true)) {
                    var seen=new HashSet<String>();
                    for(int page=0;page<total/50;page++) {
                        var result=directoryService.listPublicShops("Batch"+total,null,null,null,null,0,ranked,page,50);
                        assertThat(result.totalElements()).isEqualTo(total);
                        assertThat(result.hasNext()).isEqualTo(page<total/50-1);
                        assertThat(result.items()).hasSize(50);
                        for(var item:result.items()) {
                            assertThat(seen.add(item.slug())).isTrue();
                            assertThat(item.locality()).isEqualTo("Town");
                            assertThat(item.city()).isEqualTo("Batch"+total);
                            if(item.slug().equals(pinned)) {
                                assertThat(item.latitude()).isEqualByComparingTo("19.076");
                                assertThat(item.longitude()).isEqualByComparingTo("72.8777");
                            } else {
                                assertThat(item.latitude()).isNull();
                                assertThat(item.longitude()).isNull();
                            }
                        }
                    }
                    assertThat(seen).hasSize(total).contains(pinned);
                    var filtered=directoryService.listPublicShops("batch"+total,"town",null,"Studio 1",null,ranked?4:0,ranked,0,5);
                    assertThat(filtered.items()).hasSize(5);
                    assertThat(filtered.items()).allMatch(item->item.name().startsWith("Studio 1"));
                }
            }
        });
    }

    @Test
    void reviewLegacyRestrictionUpgrade() throws Exception {
        try(var con=postgres.createConnection("");var st=con.createStatement()) {
            st.execute("create database legacy_review");
        }
        var source=new org.springframework.jdbc.datasource.DriverManagerDataSource(
            "jdbc:postgresql://"+postgres.getHost()+":"+postgres.getMappedPort(5432)+"/legacy_review",
            postgres.getUsername(),postgres.getPassword());
        var config=org.flywaydb.core.Flyway.configure().dataSource(source);
        assertThat(config.target("25").load().migrate().migrationsExecuted).isEqualTo(25);
        var legacy=new org.springframework.jdbc.core.JdbcTemplate(source);
        legacy.execute("""
            insert into users(email,password_hash,role,account_status,email_verified)
              select lower(x)||'@example.invalid','disabled',x,'ACTIVE',true
              from unnest(array['OWNER','CUSTOMER','ADMIN']) x;
            insert into shops(public_id,owner_user_id,name,slug,shop_type,status)
              select gen_random_uuid(),id,'Legacy','legacy','GENTS','ACTIVE' from users where role='OWNER';
            insert into shop_staff(shop_id,user_id,display_name) select id,owner_user_id,'Owner' from shops;
            insert into shop_chairs(shop_id,number,name,status) select id,1,'Chair','ACTIVE' from shops;
            insert into shop_services(shop_id,name,category,price,duration,buffer,status)
              select id,'Haircut','HAIR',100,30,0,'ACTIVE' from shops;
            insert into gg_visits(id,customer,shop,staff,chair,service,starts,finishes,released,price,token,
                notes,state,deadline,payment,actor,source)
              select gen_random_uuid(),u.id,s.id,t.id,c.id,x.id,now()-interval '2 hours',now()-interval '1 hour',
                now(),100,500,'','DONE',now(),'mock_payment',s.owner_user_id,'ONLINE'
                from users u,shops s,shop_staff t,shop_chairs c,shop_services x where u.role='CUSTOMER';
            insert into booking_preferences(recipient,review_opt_in,rebook_opt_in)
              select customer,true,true from gg_visits on conflict(recipient) do update set review_opt_in=true,rebook_opt_in=true;
            insert into review_receipts(visit,shop,recipient,performer,completed,received,performed)
              select id,shop,customer,actor,now(),now(),now() from gg_visits;
            insert into visit_reviews(visit,subject,rating,body)
              select id,'SALON',5,'Preserved' from gg_visits;
            insert into media_assets(id,provider,object_key,actor,shop,kind,target,state,format,width,height,bytes,asset_version,expires)
              select gen_random_uuid(),'mock','fixture',r.recipient,r.shop,'REVIEW',v.media_target,'READY','jpg',640,480,1000,1,now()
              from visit_reviews v join review_receipts r on r.visit=v.visit;
            insert into retention_jobs(visit,kind,due,status) select id,'REBOOK',now(),'SUPPRESSED' from gg_visits;
            update review_receipts set restricted=true;
            insert into review_fraud_restrictions(visit,actor,case_reference)
              select v.id,u.id,gen_random_uuid() from gg_visits v,users u where u.role='ADMIN';
            """);
        String audit="select visit,actor,case_reference,decided_at,reason from review_fraud_restrictions";
        var original=legacy.queryForMap(audit);
        UUID id=(UUID)original.get("visit");
        assertThat(config.target("26").load().migrate().migrationsExecuted).isOne();
        assertThat(legacy.queryForMap(audit)).isEqualTo(original);
        assertThat(legacy.queryForObject("select count(*) from eligible_ratings",Integer.class)).isZero();
        login((long)original.get("actor"));
        var service=new ReviewDiscussion(new SalonAccess(legacy));
        var tx=new TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(source));
        tx.executeWithoutResult(status->{
            var incident=(Map<?,?>)service.activeRestriction(id);
            service.reverse(id,new ReviewDiscussion.Reversal((UUID)incident.get("decision"),ReviewDiscussion.Correction.CASE_OVERTURNED));
        });
        assertThat(config.target("27").load().migrate().migrationsExecuted).isOne();
        var latest=config.target("latest").load();
        assertThat(latest.migrate().migrationsExecuted).isEqualTo(32);
        latest.validate();
        assertThat(legacy.queryForMap(audit)).isEqualTo(original);
        assertThat(legacy.queryForObject("select rating from eligible_ratings",Integer.class)).isEqualTo(5);
        assertThat(legacy.queryForObject("select state from media_assets",String.class)).isEqualTo("READY");
        assertThat(legacy.queryForObject("select status from retention_jobs where suppressed_by is null",String.class)).isEqualTo("SUPPRESSED");
    }

    // Observe an actual PostgreSQL wait on this transaction, rather than assuming
    // that starting a thread or sleeping means its SQL reached the intended lock.
    private String blockedSql(int blocker,Future<?> waiting) {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(!waiting.isDone() && System.nanoTime()<deadline) {
            db.queryForList("select pg_stat_clear_snapshot()");
            var sql=db.queryForList("""
                select query from pg_stat_activity where datname=current_database()
                and wait_event_type='Lock' and ?=any(pg_blocking_pids(pid))
                """,String.class,blocker);
            if(!sql.isEmpty()) return sql.getFirst();
            java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        throw new AssertionError("Expected a blocked transaction, completed="+waiting.isDone());
    }

    @Test
    void reviewFinalizationHoldsBudgetAcrossExpiry() throws Exception {
        var pair=twoCustomerReviews();
        var paused=new CompletableFuture<Integer>();
        var release=new CountDownLatch(1);
        // Pause the real final transaction after its READY write. Neither the
        // decoder nor the mocked provider runs inside this transaction.
        var template=new TransactionTemplate(transactions) {
            @Override public <T> T execute(org.springframework.transaction.support.TransactionCallback<T> work) {
                return super.execute(status->{
                    T result=work.doInTransaction(status);
                    if(result instanceof MediaLibrary.Item) {
                        paused.complete(db.queryForObject("select pg_backend_pid()",Integer.class));
                        awaitRelease(release);
                    }
                    return result;
                });
            }
        };
        var clock=mock(Clock.class);
        var now=new java.util.concurrent.atomic.AtomicReference<>(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        when(clock.instant()).thenAnswer(call->now.get());
        var library=new MediaLibrary(new SalonAccess(db),storage,template,clock,processor);
        library.reviewShopLimit=1;
        library.grants=media.grants;
        library.maxBytes=media.maxBytes;
        library.maxEdge=media.maxEdge;
        library.maxPixels=media.maxPixels;
        login(pair.one());
        var grant=library.authorize(pair.targets().getFirst(),34000,"jpg",null);
        now.set(grant.expires().minusSeconds(1));
        try(var workers=Executors.newFixedThreadPool(2)) {
            var finishing=workers.submit(()->{
                login(pair.one());
                try {return library.finish(grant.id(),java.io.InputStream.nullInputStream());}
                finally {clear();}
            });
            Future<Boolean> second;
            try {
                int blocker=paused.get(10,TimeUnit.SECONDS);
                now.set(grant.expires().plusSeconds(1));
                assertThat(db.queryForObject("select state from media_assets where id=? and expires<?",
                    String.class,grant.id(),Timestamp.from(now.get()))).isEqualTo("PENDING");
                second=workers.submit(()->{
                    login(pair.two());
                    try {library.authorize(pair.targets().getLast(),34000,"jpg",null);return true;}
                    catch(ConflictException full) {return false;}
                    finally {clear();}
                });
                assertThat(blockedSql(blocker,second)).contains("pg_advisory_xact_lock");
            } finally {release.countDown();}
            assertThat(finishing.get(10,TimeUnit.SECONDS).id()).isEqualTo(grant.id());
            assertThat(second.get(10,TimeUnit.SECONDS)).isFalse();
            assertThat(db.queryForList("select state from media_assets where shop=? and kind='REVIEW'",
                String.class,shop)).containsExactly("READY");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={true,false})
    void reviewSameOwnerReportAndReply(boolean reportFirst) throws Exception {
        UUID visit=completeLinkedReviewVisit();
        login(visitCustomer(visit));
        reviews.confirm(visit,ReviewService.Confirmation.RECEIVED);
        UUID review=reviews.publish(visit,ReviewService.Subject.SALON,
            new tools.jackson.databind.ObjectMapper().createObjectNode().put("rating",4));
        var ready=new CompletableFuture<Integer>();
        var release=new CountDownLatch(1);
        Runnable reply=()->discussion.reply(review,new ReviewDiscussion.Message("Thank you",0));
        Runnable report=()->discussion.report(review,ReviewDiscussion.Reason.SPAM);
        try(var workers=Executors.newFixedThreadPool(2)) {
            var first=workers.submit(()->{
                login(owner);
                try {
                    new TransactionTemplate(transactions).executeWithoutResult(status->{
                        db.queryForObject("select id from users where id=? for update",Long.class,owner);
                        ready.complete(db.queryForObject("select pg_backend_pid()",Integer.class));
                        awaitRelease(release);
                        (reportFirst?report:reply).run();
                    });
                } finally {clear();}
            });
            Future<?> second;
            try {
                int blocker=ready.get(10,TimeUnit.SECONDS);
                second=workers.submit(()->{
                    login(owner);
                    try {(reportFirst?reply:report).run();}
                    finally {clear();}
                });
                assertThat(blockedSql(blocker,second)).contains("from users","for update");
                new TransactionTemplate(transactions).executeWithoutResult(status->
                    db.queryForObject("select visit from review_receipts where visit=? for update nowait",UUID.class,visit));
            } finally {release.countDown();}
            first.get(10,TimeUnit.SECONDS);
            second.get(10,TimeUnit.SECONDS);
        }
        assertThat(db.queryForObject("select count(*) from review_reports where review=? and reporter=?",Integer.class,review,owner)).isOne();
        assertThat(db.queryForObject("select body from review_replies where review=? and actor=?",String.class,review,owner)).isEqualTo("Thank you");
        assertThat(db.queryForObject("select count(*) from review_history where review=? and action='REPLY' and actor=? and revision=1",
            Integer.class,review,owner)).isOne();
        login(owner);
        assertThatThrownBy(()->report.run()).isInstanceOf(ConflictException.class);
    }

    private Process forkWorker(String mode, UUID visit, java.nio.file.Path dir) throws Exception {
        var cp=System.getProperty("surefire.test.class.path",System.getProperty("java.class.path"));
        var args=java.nio.file.Files.createTempFile(dir,"worker",".args");
        java.nio.file.Files.writeString(args,"-cp \""+cp.replace('\\','/')+"\"");
        var pb=new ProcessBuilder(ProcessHandle.current().info().command().orElseThrow(),
            "@"+args,RetentionWorkerFixture.class.getName(),mode,visit.toString());
        pb.environment().put("FIXTURE_URL",postgres.getJdbcUrl());
        pb.environment().put("FIXTURE_USER",postgres.getUsername());
        pb.environment().put("FIXTURE_PASSWORD",postgres.getPassword());
        return pb.redirectErrorStream(true).start();
    }

    private void runWorkers(UUID visit,java.nio.file.Path dir,boolean crash) throws Exception {
        List<Process> workers=new ArrayList<>();
        try {
            for(int i=0;i<(crash?1:2);i++) workers.add(forkWorker(crash?"crash":"dispatch",visit,dir));
            for(var process:workers) {
                var ready=CompletableFuture.supplyAsync(()->process.inputReader().lines().anyMatch("WORKER_READY"::equals));
                assertThat(ready.get(25,TimeUnit.SECONDS)).isTrue();
            }
            for(var process:workers) {
                process.getOutputStream().write(1);
                process.getOutputStream().flush();
            }
            for(var process:workers) {
                assertThat(process.waitFor(30,TimeUnit.SECONDS)).isTrue();
                assertThat(process.exitValue()).isEqualTo(crash?73:0);
            }
        } finally {
            for(var process:workers) if(process.isAlive()) process.destroyForcibly().waitFor(5,TimeUnit.SECONDS);
        }
    }

    @Test
    void reviewForkedCrashRecovery(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        UUID visit=completeLinkedReviewVisit();
        login(visitCustomer(visit));
        retention.consent(Retention.Kind.REVIEW,true);
        attest(visit);
        String job="select status from retention_jobs where visit=? and kind='REVIEW'";
        String inboxCount="select count(*) from booking_inbox where visit=? and event='REVIEW'";
        runWorkers(visit,dir,true);
        assertThat(db.queryForObject(job,String.class,visit)).isEqualTo("WAITING");
        assertThat(db.queryForObject(inboxCount,Integer.class,visit)).isZero();
        runWorkers(visit,dir,false);
        retention.dispatch();
        assertThat(db.queryForObject(job,String.class,visit)).isEqualTo("DONE");
        assertThat(db.queryForObject(inboxCount,Integer.class,visit)).isOne();
    }

    @Test
    void reviewExactDeadlines() throws Exception {
        UUID visit=completeLinkedReviewVisit();
        attest(visit);
        var score=new tools.jackson.databind.ObjectMapper().createObjectNode().put("rating",4);
        // Only this rolled-back transaction resolves clock_timestamp() to a frozen instant.
        new TransactionTemplate(transactions).executeWithoutResult(tx->{
            tx.setRollbackOnly();
            db.execute("create schema review_test_clock");
            db.execute("""
                create function review_test_clock.clock_timestamp() returns timestamptz
                language sql as 'select transaction_timestamp()'
                """);
            db.execute("set local search_path=review_test_clock,pg_catalog,public");
            var service=new ReviewService(new SalonAccess(db));
            for(int micros:new int[]{-1,0,1}) {
                db.update("update review_receipts set completed=now()-interval '720 hours'+?*interval '1 microsecond' where visit=?",micros,visit);
                assertThat(service.status(visit).get("open")).isEqualTo(micros>0);
                if(micros<=0) {
                    assertThatThrownBy(()->service.publish(visit,ReviewService.Subject.SALON,score))
                        .isInstanceOf(ResourceNotFoundException.class);
                }
            }
            UUID id=service.publish(visit,ReviewService.Subject.SALON,score);
            for(int micros:new int[]{-1,0,1}) {
                db.update("update visit_reviews set published=now()-interval '48 hours'+?*interval '1 microsecond' where id=?",micros,id);
                if(micros<=0) assertThatThrownBy(()->service.edit(id,0,score)).isInstanceOf(ConflictException.class);
                else service.edit(id,0,score);
            }
            assertThat(db.queryForObject("select revision from visit_reviews where id=?",Long.class,id)).isOne();
        });
    }

    @Test
    void reviewEditRaces() throws Exception {
        UUID visit=completeLinkedReviewVisit();
        attest(visit);
        long buyer=visitCustomer(visit), admin=user(slug+"mod@example.invalid","ADMIN");
        var score=new tools.jackson.databind.ObjectMapper().createObjectNode().put("rating",5);
        var id=reviews.publish(visit,ReviewService.Subject.SALON,score);
        var pool=Executors.newFixedThreadPool(2);
        try {
            for(long revision:List.of(0L,1L)) {
                var barrier=new CyclicBarrier(2);
                List<Callable<Boolean>> tasks=new ArrayList<>();
                for(int rating:List.of(2,3)) tasks.add(()->{
                    boolean hide=revision==1 && rating==3;
                    login(hide?admin:buyer);
                    try {
                        barrier.await(10,TimeUnit.SECONDS);
                        if(hide) discussion.decide(id,new ReviewDiscussion.Decision(
                            ReviewDiscussion.Action.HIDE,ReviewDiscussion.Reason.SPAM,revision));
                        else reviews.edit(id,revision,score.deepCopy().put("rating",rating));
                        return true;
                    } catch(ConflictException stale) {return false;}
                    finally {clear();}
                });
                var results=pool.invokeAll(tasks,20,TimeUnit.SECONDS);
                boolean first=results.getFirst().get();
                assertThat(results.getLast().get()).isEqualTo(!first);
                boolean hidden=revision==1 && !first;
                var row=db.queryForMap("select revision,visibility,rating::int as score from visit_reviews where id=?",id);
                assertThat(row).containsEntry("revision",revision+1).containsEntry("visibility",hidden?"HIDDEN":"PUBLISHED");
                if(!hidden) assertThat(row).containsEntry("score",first?2:3);
                assertThat(db.queryForObject("select count(*) from review_history where review=? and action='HIDE'",
                    Integer.class,id)).isEqualTo(hidden?1:0);
            }
        } finally {pool.shutdownNow();}
    }

    @Test
    void reviewGroupReassignment() throws Exception {
        prepare();
        visits.policy(shop,true);
        setBookingFlags(true,true);
        db.update("update shop_staff set user_id=? where id=?",customer,staff);
        long buyer=user(slug+"group@example.invalid","CUSTOMER");
        long replacement=user(slug+"actual@example.invalid","STAFF");
        login(buyer);
        var primary=request(true);
        var guests=List.of(new Visits.Guest("Friend",List.of(sid)));
        var preview=(Map<?,?>)visits.group(new Visits.Group(primary,guests,false,null));
        visits.group(new Visits.Group(primary,guests,false,(String)preview.get("signature")));
        UUID root=primary.id();
        UUID guest=db.queryForObject("select id from gg_visits where group_id=?",UUID.class,root);
        gateway.key="rzp_test_fixture";
        gateway.secret="fixture";
        gateway.hook="fixture";
        doReturn(Map.of("id","order_"+shop,"amount",500,"currency","INR")).when(gateway).create(root,500);
        visits.action(root,"order",null);
        var mapper=new tools.jackson.databind.ObjectMapper();
        var bytes=mapper.writeValueAsBytes(Map.of("event","payment.captured","payload",
            Map.of("payment",Map.of("entity",payment("captured",500)))));
        payments.webhook(bytes,sign(bytes));
        long next=db.queryForObject("insert into shop_staff(shop_id,user_id,display_name) values(?,?,'Actual') returning id",
            Long.class,shop,replacement);
        db.update("update gg_visits set staff=? where id=?",next,root);
        login(owner);
        for(UUID id:List.of(root,guest)) {
            Instant start=db.queryForObject("select starts from gg_visits where id=?",Timestamp.class,id).toInstant();
            var actions=new VisitActions(new SalonAccess(db),allocator,Clock.fixed(start,ZoneOffset.UTC),payments,new CancellationPolicyService(db),new FinancialLedger(db),checkinOtp,referrals,offers,salonReferrals);
            String checkinCode=db.queryForObject("select customer is not null from gg_visits where id=?",Boolean.class,id) ? issueCheckinCode(id) : null;
            new TransactionTemplate(transactions).executeWithoutResult(tx->actions.apply(id,"checkin",new Visits.Decision("checkin",null,checkinCode),10));
            for(String action:List.of("start","finish"))
                new TransactionTemplate(transactions).executeWithoutResult(tx->actions.apply(id,action,null,10));
            assertThat(state(id)).isEqualTo("DONE");
        }
        assertThat(db.queryForObject("select performer from review_receipts where visit=?",Long.class,root)).isEqualTo(replacement);
        assertThat(db.queryForObject("select count(*) from review_receipts where visit=?",Integer.class,guest)).isZero();
        login(customer);
        assertThatThrownBy(()->reviews.confirm(root,ReviewService.Confirmation.PERFORMED)).isInstanceOf(ResourceNotFoundException.class);
        login(replacement);
        reviews.confirm(root,ReviewService.Confirmation.PERFORMED);
        login(buyer);
        var score=mapper.createObjectNode().put("rating",5);
        reviews.confirm(root,ReviewService.Confirmation.RECEIVED);
        for(var subject:ReviewService.Subject.values()) {
            assertThatThrownBy(()->reviews.publish(guest,subject,score)).isInstanceOf(ResourceNotFoundException.class);
            assertThat(reviews.publish(root,subject,score)).isNotNull();
        }
    }
    @Test
    void customerCancellationPolicyUsesGlobalThenSalonOverrideWithoutInternalFields() throws Exception {
        long buyer = user(slug + "-policy-buyer@example.invalid", "CUSTOMER");
        var options = new BookingOptions(new SalonAccess(db), null, cancellationPolicies);
        login(buyer);
        var global = options.cancellationPolicy(slug);
        var effective = cancellationPolicies.effective(shop);
        assertThat(global.revision()).isEqualTo(effective.revision());
        assertThat(global.freeBeforeMinutes()).isEqualTo(effective.freeBeforeMinutes());
        assertThat(global.lateDeductionPaise()).isEqualTo(effective.lateDeductionPaise());
        assertThat(global.toString()).doesNotContain("shopId", "updatedBy", "commission");
        mvc.perform(get("/api/v1/visits/cancellation-policy").param("slug", slug)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                    .jwt(jwt -> jwt.subject(Long.toString(buyer)))
                    .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CUSTOMER"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.revision").value(global.revision()))
            .andExpect(jsonPath("$.freeBeforeMinutes").value(global.freeBeforeMinutes()));
        login(buyer);

        cancellationPolicies.update(shop, 60, 1250, owner, "Customer policy test");
        var override = options.cancellationPolicy(slug);
        assertThat(override.freeBeforeMinutes()).isEqualTo(60);
        assertThat(override.lateDeductionPaise()).isEqualTo(1250);
        assertThat(override.revision()).isEqualTo(1);
    }

    @Test
    void customerCancellationPolicyRejectsOtherRolesAndInactiveSalon() {
        var options = new BookingOptions(new SalonAccess(db), null, cancellationPolicies);
        login(owner);
        assertThatThrownBy(() -> options.cancellationPolicy(slug)).isInstanceOf(AccessDeniedException.class);
        login(user(slug + "-policy-buyer@example.invalid", "CUSTOMER"));
        db.update("update shops set status='SUSPENDED' where id=?", shop);
        assertThatThrownBy(() -> options.cancellationPolicy(slug)).isInstanceOf(
            org.springframework.web.server.ResponseStatusException.class);
    }

    @Test
    void cancellationBoundaryUsesStoredPolicyAndCapturedAmount() {
        cancellationPolicies.update(shop, 60, 1250, owner, "Boundary test");
        Instant starts = bookingTime();
        Map<String,Object> visit = new HashMap<>();
        visit.put("shop", shop);
        visit.put("payment_amount", 5000);
        assertThat(cancellationPolicies.refundAmount(visit, "cancel", starts,
            starts.minusSeconds(3600))).isEqualTo(5000);
        assertThat(cancellationPolicies.refundAmount(visit, "cancel", starts,
            starts.minusSeconds(3599))).isEqualTo(3750);
        visit.put("payment_amount", 1000);
        assertThat(cancellationPolicies.refundAmount(visit, "cancel", starts,
            starts.minusSeconds(3599))).isZero();
    }

    @Test
    void publicServiceSearchRequiresBookablePublishedAssignmentAndPreservesTotals() {
        db.update("insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code) values(?,'Road','Town','SearchCity','State','482001')", shop);
        long service = service();
        long hours = db.queryForObject("insert into shop_business_hours(shop_id,day_of_week) values(?,1) returning id", Long.class, shop);
        db.update("insert into shop_business_intervals(business_hour_id,start_time,end_time) values(?,'09:00','20:00')", hours);
        db.update("insert into staff_windows(shop_id,staff_id,weekday,kind,starts,ends) values(?,?,1,'SHIFT','09:00','18:00')", shop, staff);
        var matching = directoryService.listPublicShops("SearchCity", null, null, "Studio", null,
            0, false, 0, 10, "uT", "HAIR");
        assertThat(matching.totalElements()).isZero();
        assignments.assign(shop, staff, service, new AssignmentService.Link(null, null, true, null));
        matching = directoryService.listPublicShops("SearchCity", null, null, "Studio", null,
            0, false, 0, 10, "uT", "HAIR");
        assertThat(matching.totalElements()).isOne();
        assertThat(matching.items()).hasSize(1);
        assertThat(directoryService.listPublicShops("SearchCity", null, null, "Different", null,
            0, false, 0, 10, "Cut", "HAIR").totalElements()).isZero();
        assertThat(directoryService.listPublicShops("SearchCity", null, null, null, null,
            0, false, 1, 10, "Cut", "HAIR").totalElements()).isOne();
        assertThat(directoryService.listPublicShops("SearchCity", null, null, null, null,
            0, false, 0, 10, "%", "HAIR").totalElements()).isZero();
        long second = (Long) catalog.save(shop, null,
            new CatalogService.Item("Trim", "Description", "BEARD", BigDecimal.TEN, 30,
                5, true, 0, "ACTIVE", null)).get("id");
        assignments.assign(shop, staff, second, new AssignmentService.Link(null, null, true, null));
        assertThat(directoryService.listPublicShops("SearchCity", null, null, null, null,
            0, false, 0, 10, "Cut", "BEARD").totalElements()).isZero();
        assertThat(directoryService.listPublicShops("SearchCity", null, null, null, null,
            0, false, 0, 10, "Trim", "BEARD").totalElements()).isOne();
        assertThat(directoryService.listPublicShops("SearchCity", null, null, null, null,
            0, false, 0, 10).totalElements()).isOne();
        db.update("update shop_services set status='INACTIVE' where id=?", service);
        assertThat(directoryService.listPublicShops("SearchCity", null, null, null, null,
            0, false, 0, 10, "Cut", "HAIR").totalElements()).isZero();
    }

    @Test
    void publicStartingPriceUsesEffectiveStaffPriceAndMatchingRange() {
        db.update("insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code) values(?,'Road','Town','PriceCity','State','482001')", shop);
        long day = db.queryForObject("insert into shop_business_hours(shop_id,day_of_week) values(?,1) returning id", Long.class, shop);
        db.update("insert into shop_business_intervals(business_hour_id,start_time,end_time) values(?,'09:00','20:00')", day);
        db.update("insert into staff_windows(shop_id,staff_id,weekday,kind,starts,ends) values(?,?,1,'SHIFT','09:00','18:00')", shop, staff);
        var empty = directoryService.listPublicShops("PriceCity", null, null, null, null, 0, false, 0, 10);
        assertThat(empty.items().getFirst().startingPricePaise()).isNull();
        long cut = service();
        assignments.assign(shop, staff, cut, new AssignmentService.Link(new BigDecimal("5.25"), null, true, null));
        long trim = (Long) catalog.save(shop, null,
            new CatalogService.Item("Trim", "Description", "BEARD", new BigDecimal("8.00"), 30,
                5, true, 0, "ACTIVE", null)).get("id");
        assignments.assign(shop, staff, trim, new AssignmentService.Link(null, null, true, null));
        var general = directoryService.listPublicShops("PriceCity", null, null, null, null, 0, false, 0, 10);
        assertThat(general.items().getFirst().startingPricePaise()).isEqualTo(525);
        assertThat(general.items().getFirst().matchingStartingPricePaise()).isNull();
        var matching = directoryService.listPublicShops("PriceCity", null, null, null, null,
            0, false, 0, 10, "Trim", "BEARD", 800L, 800L, "PRICE_ASC", false);
        assertThat(matching.totalElements()).isOne();
        assertThat(matching.items().getFirst().startingPricePaise()).isEqualTo(525);
        assertThat(matching.items().getFirst().matchingStartingPricePaise()).isEqualTo(800);
        assertThat(directoryService.listPublicShops("PriceCity", null, null, null, null,
            0, false, 1, 10, "Trim", "BEARD", 800L, 800L, "PRICE_ASC", false).totalElements()).isOne();
        assertThat(directoryService.listPublicShops("PriceCity", null, null, null, null,
            0, false, 0, 10, "Trim", "BEARD", 801L, 900L, null, false).totalElements()).isZero();
        db.update("update staff_services set custom_price=0 where shop_id=? and staff_id=? and service_id=?",shop,staff,cut);
        assertThat(directoryService.listPublicShops("PriceCity", null, null, null, null,
            0, false, 0, 10).items().getFirst().startingPricePaise()).isZero();
        db.update("update staff_services set active=false where shop_id=? and staff_id=? and service_id=?",shop,staff,cut);
        assertThat(directoryService.listPublicShops("PriceCity", null, null, null, null,
            0, false, 0, 10).items().getFirst().startingPricePaise()).isEqualTo(800);
    }

    @Test
    void publicPriceBoundsRejectInvalidRangesAndSort() {
        assertThatThrownBy(() -> directoryService.listPublicShops(null,null,null,null,null,
            0,false,0,10,null,null,-1L,null,null,false)).isInstanceOf(
                com.gullygroom.common.exception.BusinessRuleException.class);
        assertThatThrownBy(() -> directoryService.listPublicShops(null,null,null,null,null,
            0,false,0,10,null,null,100L,99L,null,false)).isInstanceOf(
                com.gullygroom.common.exception.BusinessRuleException.class);
        assertThatThrownBy(() -> directoryService.listPublicShops(null,null,null,null,null,
            0,false,0,10,null,null,null,null,"UNKNOWN",false)).isInstanceOf(
                com.gullygroom.common.exception.BusinessRuleException.class);
    }

    @Test
    void publicPriceSortKeepsUnknownPricesLastAndTotalsStable() {
        db.update("insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code) values(?,'Road','Town','SortCity','State','482001')", shop);
        long service = service();
        assignments.assign(shop, staff, service, new AssignmentService.Link(new BigDecimal("5.25"), null, true, null));
        long hours = db.queryForObject("insert into shop_business_hours(shop_id,day_of_week) values(?,1) returning id", Long.class, shop);
        db.update("insert into shop_business_intervals(business_hour_id,start_time,end_time) values(?,'09:00','20:00')", hours);
        db.update("insert into staff_windows(shop_id,staff_id,weekday,kind,starts,ends) values(?,?,1,'SHIFT','09:00','18:00')", shop, staff);
        long other = db.queryForObject("insert into shops(public_id,owner_user_id,name,slug,shop_type,status) values(gen_random_uuid(),?,'Unpriced',?,'GENTS','ACTIVE') returning id",
            Long.class, owner, slug + "-unpriced");
        db.update("insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code) values(?,'Road','Town','SortCity','State','482001')", other);
        for (String sort : List.of("PRICE_ASC", "PRICE_DESC")) {
            var page = directoryService.listPublicShops("SortCity",null,null,null,null,
                0,false,0,1,null,null,null,null,sort,false);
            assertThat(page.totalElements()).isEqualTo(2);
            assertThat(page.items()).hasSize(1);
            assertThat(page.items().getFirst().startingPricePaise()).isEqualTo(525);
            var second = directoryService.listPublicShops("SortCity",null,null,null,null,
                0,false,1,1,null,null,null,null,sort,false);
            assertThat(second.totalElements()).isEqualTo(2);
            assertThat(second.items().getFirst().startingPricePaise()).isNull();
        }
    }

    @Test
    void publicOpenNowUsesLocalHoursAndHolidayOverride() {
        db.update("insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code,timezone) values(?,'Road','Town','HoursCity','State','482001','Asia/Kolkata')", shop);
        var unknown = directoryService.listPublicShops("HoursCity",null,null,null,null,0,false,0,10);
        assertThat(unknown.items().getFirst().openState()).isEqualTo("UNKNOWN");
        assertThat(directoryService.listPublicShops("HoursCity",null,null,null,null,
            0,false,0,10,null,null,null,null,null,true).totalElements()).isZero();
        long hours = db.queryForObject("insert into shop_business_hours(shop_id,day_of_week) values(?,extract(isodow from now() at time zone 'Asia/Kolkata')) returning id", Long.class, shop);
        db.update("insert into shop_business_intervals(business_hour_id,start_time,end_time) values(?,'00:00','23:59:59')",hours);
        assertThat(directoryService.listPublicShops("HoursCity",null,null,null,null,
            0,false,0,10,null,null,null,null,null,true).items().getFirst().openState()).isEqualTo("OPEN");
        db.update("insert into shop_holidays(id,shop_id,start_date,end_date,closed,reason) select gen_random_uuid(),?,(now() at time zone 'Asia/Kolkata')::date,(now() at time zone 'Asia/Kolkata')::date,true,'Closed fixture'", shop);
        assertThat(directoryService.listPublicShops("HoursCity",null,null,null,null,
            0,false,0,10,null,null,null,null,null,true).totalElements()).isZero();
        assertThat(directoryService.listPublicShops("HoursCity",null,null,null,null,
            0,false,0,10).items().getFirst().openState()).isEqualTo("CLOSED");
    }

    @Test
    void customerFinancialResponsesOmitInternalCommercialFields() throws Exception {
        prepare();
        login(user(slug + "financial-buyer@example.invalid", "CUSTOMER"));
        var hold = request(false);
        var quote = visits.customerQuote(hold.pick());
        var json = new tools.jackson.databind.ObjectMapper().writeValueAsString(quote);
        assertThat(json).contains("serviceAmountPaise", "customerFeePaise", "customerTotalPaise",
            "platformChargePaise", "salonAmountPaise");
        assertThat(json).doesNotContain("commissionPaise", "platformRevenuePaise", "commissionRateBps",
            "policyId", "commissionMinimumPaise");
        visits.hold(hold);
        var customerRows = (Map<?, ?>) visits.list(false, false);
        var row = (Map<String,Object>) ((List<?>) customerRows.get("rows")).getFirst();
        assertThat(row).containsKeys("service_amount_paise", "customer_fee_paise",
            "platform_charge_paise", "customer_total_paise", "salon_amount_paise");
        assertThat(row).doesNotContainKeys("commission_paise", "platform_revenue_paise",
            "pricing_policy_revision", "pricing_model");
        login(owner);
        var ownerRows = (Map<?, ?>) visits.list(true, false);
        var ownerRow = (Map<String,Object>) ((List<?>) ownerRows.get("rows")).getFirst();
        assertThat(ownerRow).containsKeys("commission_paise", "platform_revenue_paise");
    }
}
