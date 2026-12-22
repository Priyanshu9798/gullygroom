package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class AssignmentService {

    record Link(
        @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal customPrice,
        @Min(5) @Max(240) Integer customDuration,
        boolean active,
        Long version
    ) {}

    record Offer(long staffId, long serviceId, String name, ServiceTerms terms) {}

    private final SalonAccess access;

    AssignmentService(SalonAccess access) {
        this.access = access;
    }

    void assign(long shop, long staff, long service, Link link) {
        access.lock(shop);
        access.one(
            """
            select t.id from shop_staff t join shop_services s on s.shop_id=t.shop_id
            where t.shop_id=? and t.id=? and s.id=? and t.status<>'ARCHIVED' and s.status<>'ARCHIVED'
            """,
            shop,
            staff,
            service
        );
        if (!link.active) access.protectVisits(shop, staff, null, service);
        if (link.version == null) {
            access.db.update(
                """
                insert into staff_services(shop_id,staff_id,service_id,custom_price,custom_duration,active)
                values(?,?,?,?,?,?)
                """,
                shop,
                staff,
                service,
                link.customPrice,
                link.customDuration,
                link.active
            );
        } else {
            SalonAccess.changed(
                access.db.update(
                    """
                    update staff_services set custom_price=?,custom_duration=?,active=?,version=version+1,updated_at=now()
                    where shop_id=? and staff_id=? and service_id=? and version=?
                    """,
                    link.customPrice,
                    link.customDuration,
                    link.active,
                    shop,
                    staff,
                    service,
                    link.version
                )
            );
        }
    }

    List<Map<String, Object>> links(long shop) {
        access.owner(shop);
        return access.db.queryForList("select * from staff_services where shop_id=?", shop);
    }

    // One projection for both directions of the public directory. Intervals require additional checks.
    List<Offer> offers(long shop, Long staff, Long service) {
        return access.db.query(
            """
            select m.staff_id,m.service_id,s.name,s.price,s.duration,s.buffer,m.custom_price,m.custom_duration
            from staff_services m join shop_staff t on m.staff_id=t.id and m.shop_id=t.shop_id
            join shop_services s on m.service_id=s.id and m.shop_id=s.shop_id
            where m.shop_id=? and m.active and t.status='ACTIVE' and t.bookable and s.status='ACTIVE'
            and m.staff_id=coalesce(?,m.staff_id) and m.service_id=coalesce(?,m.service_id)
            and exists(select 1 from staff_windows w where w.staff_id=t.id and w.kind='SHIFT')
            order by s.display_order,s.name
            """,
            (rs, i) ->
                new Offer(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getString(3),
                    ServiceTerms.resolve(
                        rs.getBigDecimal(4),
                        rs.getInt(5),
                        rs.getInt(6),
                        rs.getBigDecimal(7),
                        rs.getObject(8, Integer.class)
                    )
                ),
            shop,
            staff,
            service
        );
    }

    List<Offer> mine(long shop, long staff) {
        access.member(shop, staff);
        return access.db.query(
            """
            select m.staff_id,m.service_id,s.name,s.price,s.duration,s.buffer,m.custom_price,m.custom_duration
            from staff_services m join shop_services s on s.id=m.service_id
            where m.shop_id=? and m.staff_id=? and m.active and s.status='ACTIVE'
            """,
            (rs, i) ->
                new Offer(
                    rs.getLong(1),
                    rs.getLong(2),
                    rs.getString(3),
                    ServiceTerms.resolve(
                        rs.getBigDecimal(4),
                        rs.getInt(5),
                        rs.getInt(6),
                        rs.getBigDecimal(7),
                        rs.getObject(8, Integer.class)
                    )
                ),
            shop,
            staff
        );
    }
}
