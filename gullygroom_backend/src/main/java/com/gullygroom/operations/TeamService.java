package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class TeamService {

    record Profile(
        @NotBlank @Size(max = 100) String displayName,
        @Size(max = 100) String title,
        @Size(max = 800) String bio,
        @Min(0) @Max(90) Integer experience,
        @NotNull @Pattern(regexp = "TRAINEE|JUNIOR|SENIOR") String level,
        @Size(max = 160) String specialization,
        boolean bookable,
        boolean self,
        Long version
    ) {}

    record Status(
        @NotNull @Pattern(regexp = "ACTIVE|INACTIVE|SUSPENDED|ARCHIVED") String status,
        @NotNull Long version
    ) {}

    private final SalonAccess access;

    TeamService(SalonAccess access) {
        this.access = access;
    }

    List<Map<String, Object>> team(long shop) {
        access.owner(shop);
        return access.db.queryForList(
            "select *,user_id=? as self from shop_staff where shop_id=? order by id", access.actor(), shop);
    }

    Map<String, Object> detail(long shop, long staff) {
        access.owner(shop);
        return access.one("select * from shop_staff where shop_id=? and id=?", shop, staff);
    }

    List<Map<String, Object>> mine() {
        access.barber();
        return access.db.queryForList(
            """
            select t.*,s.name shop_name,coalesce(a.timezone,'Asia/Kolkata') timezone
            from shop_staff t join shops s on s.id=t.shop_id left join shop_addresses a on a.shop_id=s.id
            where t.user_id=? and t.status='ACTIVE' order by s.name
            """,
            access.actor()
        );
    }

    Map<String, Object> save(long shop, Long staff, Profile p) {
        access.lock(shop);
        if (staff != null && !p.bookable) access.protectVisits(shop, staff, null, null);
        if (staff == null) {
            if (!p.self) throw new BusinessRuleException("Invite a registered staff account instead.");
            staff = access.db.queryForObject(
                """
                insert into shop_staff(shop_id,user_id,display_name,title,bio,experience,level,specialization,bookable)
                values(?,?,?,?,?,?,?,?,?) returning id
                """,
                Long.class,
                shop,
                access.actor(),
                p.displayName.strip(),
                p.title,
                p.bio,
                p.experience,
                p.level,
                p.specialization,
                p.bookable
            );
        } else {
            SalonAccess.changed(
                access.db.update(
                    """
                    update shop_staff set display_name=?,title=?,bio=?,experience=?,level=?,specialization=?,bookable=?,
                    version=version+1,updated_at=now() where shop_id=? and id=? and version=? and status<>'ARCHIVED'
                    """,
                    p.displayName.strip(),
                    p.title,
                    p.bio,
                    p.experience,
                    p.level,
                    p.specialization,
                    p.bookable,
                    shop,
                    staff,
                    p.version
                )
            );
        }
        return detail(shop, staff);
    }

    void status(long shop, long staff, Status p) {
        access.lock(shop);
        if (!"ACTIVE".equals(p.status)) access.protectVisits(shop, staff, null, null);
        SalonAccess.changed(
            access.db.update(
                """
                update shop_staff set status=?, archived_at=case when ?='ARCHIVED' then now() end,
                version=version+1,updated_at=now() where shop_id=? and id=? and version=? and status<>'ARCHIVED'
                """,
                p.status,
                p.status,
                shop,
                staff,
                p.version
            )
        );
        if (!p.status.equals("ACTIVE")) access.db.update(
            """
            update shop_chairs set preferred_staff_id=null,version=version+1,updated_at=now()
            where shop_id=? and preferred_staff_id=? and status<>'ARCHIVED'
            """,
            shop,
            staff
        );
    }
}
