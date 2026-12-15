package com.gullygroom.operations;

import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Opt in only on a disposable development database. No usable login is seeded. */
@Component
@Profile("dev & !prod")
@ConditionalOnProperty(name = "app.demo.salon", havingValue = "true")
class DevelopmentSalon implements ApplicationRunner {

    private final JdbcTemplate db;

    DevelopmentSalon(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        db.execute("select pg_advisory_xact_lock(90404)");
        if (
            db.queryForObject(
                "select exists(select 1 from shops where slug='royal-barber-dev')",
                Boolean.class
            )
        ) return;
        long owner = db.queryForObject(
            """
            insert into users(email,password_hash,role,account_status,email_verified)
            values('royal-owner@example.invalid','disabled','OWNER','ACTIVE',true) returning id
            """,
            Long.class
        );
        db.update("insert into user_profiles(user_id,full_name) values(?,'Demo Owner')", owner);
        long shop = db.queryForObject(
            """
            insert into shops(public_id,owner_user_id,name,slug,shop_type,status,verified_at)
            values(?,?,'The Royal Barber Studio','royal-barber-dev','BARBER_SHOP','ACTIVE',now()) returning id
            """,
            Long.class,
            UUID.randomUUID(),
            owner
        );
        db.update(
            """
            insert into shop_addresses(shop_id,address_line_1,locality,city,state,postal_code)
            values(?,'Demo Lane','Wright Town','Jabalpur','Madhya Pradesh','482001')
            """,
            shop
        );
        db.update(
            "insert into shop_business_hours(shop_id,day_of_week,closed) select ?,d,d=7 from generate_series(1,7) d",
            shop
        );
        db.update(
            """
            insert into shop_business_intervals(business_hour_id,start_time,end_time)
            select id,'09:00','20:00' from shop_business_hours where shop_id=? and not closed
            """,
            shop
        );
        db.update(
            """
            insert into shop_staff(shop_id,display_name,level,experience,bookable)
            values(?,'Rahul Sharma','SENIOR',8,true),(?,'Aman Verma','JUNIOR',3,true),(?,'Vikas Patel','TRAINEE',1,true)
            """,
            shop,
            shop,
            shop
        );
        db.update(
            """
            insert into shop_services(shop_id,name,category,price,duration,buffer,status)
            select ?,name,category,price,duration,5,'ACTIVE' from (values
            ('Classic Haircut','HAIR',150,30),('Premium Haircut','HAIR',250,40),
            ('Beard Trimming','BEARD',80,15),('Haircut and Beard Combo','HAIR',220,45),
            ('Kids Haircut','KIDS',120,25),('Facial','FACE',500,60),('Head Massage','OTHER',200,20))
            as svc(name,category,price,duration)
            """,
            shop
        );
        db.update(
            """
            insert into staff_services(shop_id,staff_id,service_id,active)
            select t.shop_id,t.id,s.id,true from shop_staff t join shop_services s on t.shop_id=s.shop_id
            where t.shop_id=? and (t.level<>'TRAINEE' or s.category='OTHER')
            """,
            shop
        );
        db.update(
            """
            insert into staff_windows(shop_id,staff_id,weekday,kind,starts,ends)
            select ?,t.id,d,k,a,b from shop_staff t cross join generate_series(1,6) d
            cross join (values('SHIFT',time '09:00',time '18:00'),('BREAK',time '13:00',time '13:30')) w(k,a,b)
            where t.shop_id=?
            """,
            shop,
            shop
        );
        db.update(
            """
            insert into shop_chairs(shop_id,number,name,status,preferred_staff_id)
            select ?,n,'Chair '||n,'ACTIVE',case when n<3 then id end
            from (select id,row_number() over(order by id) n from shop_staff where shop_id=?) x
            """,
            shop,
            shop
        );
        db.update(
            """
            insert into staff_leaves(shop_id,staff_id,starts,ends,reason,status)
            select ?,id,now()+interval '1 day',now()+interval '2 days','Training','PENDING' from shop_staff where shop_id=? and level='JUNIOR'
            """,
            shop,
            shop
        );
        db.update(
            """
            insert into chair_unavailability(shop_id,chair_id,starts,ends,reason,created_by)
            select ?,id,now()+interval '1 hour',now()+interval '2 hours','Cleaning',? from shop_chairs where shop_id=? and number=2
            """,
            shop,
            owner,
            shop
        );
    }
}
