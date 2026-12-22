package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class ChairService {

    record Chair(
        @Min(1) @Max(4) int number,
        @NotBlank @Size(max = 80) String name,
        @Size(max = 500) String description,
        Long preferredStaffId,
        @NotNull @Pattern(regexp = "ACTIVE|INACTIVE|MAINTENANCE") String status,
        Long version
    ) {}

    record Period(@NotNull Instant starts, @NotNull Instant ends, @NotBlank @Size(max = 500) String reason) {}

    private final SalonAccess access;

    ChairService(SalonAccess access) {
        this.access = access;
    }

    List<Map<String, Object>> chairs(long shop) {
        access.owner(shop);
        return access.db.queryForList("select * from shop_chairs where shop_id=? order by number", shop);
    }

    Map<String, Object> detail(long shop, long id) {
        access.owner(shop);
        return access.one("select * from shop_chairs where shop_id=? and id=?", shop, id);
    }

    Map<String, Object> save(long shop, Long id, Chair p) {
        access.lock(shop);
        if (id != null && !"ACTIVE".equals(p.status)) access.protectVisits(shop, null, id, null);
        if (p.preferredStaffId != null) access.one(
            "select id from shop_staff where shop_id=? and id=? and status='ACTIVE'",
            shop,
            p.preferredStaffId
        );
        if (id == null) {
            id = access.db.queryForObject(
                """
                insert into shop_chairs(shop_id,number,name,description,preferred_staff_id,status)
                values(?,?,?,?,?,?) returning id
                """,
                Long.class,
                shop,
                p.number,
                p.name,
                p.description,
                p.preferredStaffId,
                p.status
            );
        } else {
            SalonAccess.changed(
                access.db.update(
                    """
                    update shop_chairs set number=?,name=?,description=?,preferred_staff_id=?,status=?,updated_at=now(),version=version+1
                    where shop_id=? and id=? and version=? and status<>'ARCHIVED'
                    """,
                    p.number,
                    p.name,
                    p.description,
                    p.preferredStaffId,
                    p.status,
                    shop,
                    id,
                    p.version
                )
            );
        }
        return detail(shop, id);
    }

    void archive(long shop, long id, long version) {
        access.lock(shop);
        access.protectVisits(shop, null, id, null);
        SalonAccess.changed(
            access.db.update(
                """
                update shop_chairs set status='ARCHIVED',archived_at=now(),updated_at=now(),version=version+1
                where shop_id=? and id=? and version=? and status<>'ARCHIVED'
                """,
                shop,
                id,
                version
            )
        );
    }

    List<Map<String, Object>> blocks(long shop, long id) {
        detail(shop, id);
        return access.db.queryForList(
            """
            select * from chair_unavailability where shop_id=? and chair_id=? and cancelled_at is null order by starts
            """,
            shop,
            id
        );
    }

    void block(long shop, long id, Period p) {
        access.lock(shop);
        if (!p.starts.isBefore(p.ends)) throw new BusinessRuleException("End must follow start.");
        if ("ARCHIVED".equals(detail(shop, id).get("status"))) throw new ConflictException("Chair archived.");
        access.db.update(
            """
            insert into chair_unavailability(shop_id,chair_id,starts,ends,reason,created_by)
            values(?,?,?,?,?,?)
            """,
            shop,
            id,
            java.sql.Timestamp.from(p.starts),
            java.sql.Timestamp.from(p.ends),
            p.reason,
            access.actor()
        );
    }

    void cancel(long shop, long id, long block, long version) {
        access.lock(shop);
        SalonAccess.changed(
            access.db.update(
                """
                update chair_unavailability set cancelled_at=now(),updated_at=now(),version=version+1
                where shop_id=? and chair_id=? and id=? and version=? and cancelled_at is null
                """,
                shop,
                id,
                block,
                version
            )
        );
    }
}
