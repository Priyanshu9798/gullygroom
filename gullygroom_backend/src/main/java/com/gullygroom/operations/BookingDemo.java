package com.gullygroom.operations;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("dev & !prod")
@ConditionalOnProperty(name = "app.demo.booking", havingValue = "true")
class BookingDemo implements ApplicationRunner {

    final JdbcTemplate db;
    final PasswordEncoder encoder;

    @Value("${BOOKING_DEMO_PASSWORD:}")
    String password;

    BookingDemo(JdbcTemplate db, PasswordEncoder encoder) {
        this.db = db;
        this.encoder = encoder;
    }

    long user(String role, int index) {
        String email = "gg05-" + role.toLowerCase(Locale.ROOT) + index + "@example.invalid";
        long id = db.queryForObject(
            "insert into users(email,password_hash,role,account_status,email_verified) values(?,?,?,'ACTIVE',true) returning id",
            Long.class,
            email,
            encoder.encode(password),
            role
        );
        db.update(
            "insert into user_profiles(user_id,full_name) values(?,?)",
            id,
            "Example " + role + " " + index
        );
        return id;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        try (var c = db.getDataSource().getConnection()) {
            if (
                !c
                    .getMetaData()
                    .getURL()
                    .matches(
                        "jdbc:postgresql://(localhost|127[.]0[.]0[.]1)(:[0-9]+)?/gullygroom_phase05([?].*)?"
                    ) ||
                password.length() < 12
            ) throw new IllegalStateException(
                "Booking demo requires local gullygroom_phase05 and a private demo password"
            );
        }
        seed();
    }

    void seed() {
        db.execute("select pg_advisory_xact_lock(90505)");
        if (
            Boolean.TRUE.equals(
                db.queryForObject(
                    "select exists(select 1 from shops where slug='gg05-demo-1')",
                    Boolean.class
                )
            )
        ) return;
        user("ADMIN", 1);
        for (int i = 1; i <= 5; i++) user("CUSTOMER", i);
        for (int i = 1; i <= 2; i++) {
            long shop = db.queryForObject(
                "insert into shops(public_id,owner_user_id,name,slug,shop_type,status,instant_booking,verified_at) values(gen_random_uuid(),?,?,?,'GENTS','ACTIVE',?,now()) returning id",
                Long.class,
                user("OWNER", i),
                "Example Studio " + i,
                "gg05-demo-" + i,
                i == 1
            );
            db.update(
                "insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code) values(?,'Example Lane','Demo','Jabalpur','Madhya Pradesh','482001')",
                shop
            );
            db.update(
                "insert into shop_business_hours(shop_id,day_of_week,closed) select ?,d,false from generate_series(1,7) d",
                shop
            );
            db.update(
                "insert into shop_business_intervals(business_hour_id,start_time,end_time) select id,'09:00','20:00' from shop_business_hours where shop_id=?",
                shop
            );
            for (int k = 1; k <= 2; k++) {
                db.update(
                    "insert into shop_staff(shop_id,user_id,display_name,level,bookable) values(?,?,?,'SENIOR',true)",
                    shop,
                    user("STAFF", (i - 1) * 2 + k),
                    "Example stylist " + k
                );
                db.update(
                    "insert into shop_chairs(shop_id,number,name,status) values(?,?,?,'ACTIVE')",
                    shop,
                    k,
                    "Seat " + k
                );
            }
            db.update(
                "insert into shop_services(shop_id,name,category,price,duration,buffer,status) values(?,'Trim','HAIR',150,30,5,'ACTIVE'),(?,'Shave','BEARD',90,15,5,'ACTIVE')",
                shop,
                shop
            );
            db.update(
                "insert into staff_services(shop_id,staff_id,service_id,active) select t.shop_id,t.id,s.id,true from shop_staff t join shop_services s on t.shop_id=s.shop_id where t.shop_id=?",
                shop
            );
            db.update(
                "insert into staff_windows(shop_id,staff_id,weekday,kind,starts,ends) select ?,t.id,d,k,a,b from shop_staff t cross join generate_series(1,7) d cross join (values('SHIFT',time '09:00',time '18:00'),('BREAK',time '13:00',time '13:30')) w(k,a,b) where t.shop_id=?",
                shop,
                shop
            );
        }
    }
}
