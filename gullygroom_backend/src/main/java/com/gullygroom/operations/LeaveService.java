package com.gullygroom.operations;

import com.gullygroom.common.exception.*;
import jakarta.validation.constraints.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class LeaveService {

    record Request(
        @NotNull Instant starts,
        @NotNull Instant ends,
        @NotBlank @Size(max = 500) String reason
    ) {}

    record Review(
        @NotNull Long version,
        @NotNull @Pattern(regexp = "APPROVED|REJECTED") String status,
        @Size(max = 500) String comment
    ) {}

    private final SalonAccess access;

    LeaveService(SalonAccess access) {
        this.access = access;
    }

    List<Map<String, Object>> list(long shop, Long staff) {
        if (staff == null) access.owner(shop);
        else access.member(shop, staff);
        return access.db.queryForList(
            """
            select * from staff_leaves where shop_id=? and staff_id=coalesce(?,staff_id) order by starts desc
            """,
            shop,
            staff
        );
    }

    void create(long shop, long staff, Request p, boolean authorized) {
        if (!p.starts.isBefore(p.ends)) throw new BusinessRuleException("End must follow start.");
        if (authorized) access.lock(shop);
        else access.member(shop, staff);
        var row = access.one(
            "select user_id from shop_staff where shop_id=? and id=? and status='ACTIVE' for update",
            shop,
            staff
        );
        if (authorized && Objects.equals(row.get("user_id"), access.actor())) throw new AccessDeniedException(
            "Cannot approve your own leave."
        );
        access.db.update(
            """
            insert into staff_leaves(shop_id,staff_id,starts,ends,reason,status,reviewed_by,reviewed_at)
            values(?,?,?,?,?,?,?,case when ? then now() end)
            """,
            shop,
            staff,
            Timestamp.from(p.starts),
            Timestamp.from(p.ends),
            p.reason,
            authorized ? "APPROVED" : "PENDING",
            authorized ? access.actor() : null,
            authorized
        );
    }

    void cancel(long shop, long staff, long id, long version) {
        access.member(shop, staff);
        SalonAccess.changed(
            access.db.update(
                """
                update staff_leaves set status='CANCELLED',version=version+1,updated_at=now()
                where shop_id=? and staff_id=? and id=? and status='PENDING' and version=?
                """,
                shop,
                staff,
                id,
                version
            )
        );
    }

    void review(long shop, long id, Review p) {
        access.lock(shop);
        if (
            p.status.equals("REJECTED") && (p.comment == null || p.comment.isBlank())
        ) throw new BusinessRuleException("Explain the rejection.");
        var row = access.one(
            """
            select t.user_id from staff_leaves l join shop_staff t on l.staff_id=t.id
            where l.shop_id=? and l.id=? for update of l
            """,
            shop,
            id
        );
        if (Objects.equals(row.get("user_id"), access.actor())) throw new AccessDeniedException(
            "Cannot review your own leave."
        );
        SalonAccess.changed(
            access.db.update(
                """
                update staff_leaves set status=?,reviewed_by=?,reviewed_at=now(),comment=?,updated_at=now(),version=version+1
                where shop_id=? and id=? and status='PENDING' and version=?
                """,
                p.status,
                access.actor(),
                p.comment,
                shop,
                id,
                p.version
            )
        );
    }
}
