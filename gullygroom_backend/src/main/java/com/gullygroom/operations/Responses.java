package com.gullygroom.operations;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/** Explicit response allowlists. Database additions cannot expose new fields automatically. */
final class Responses {

    private Responses() {}

    static Instant time(Object value) {
        return value == null ? null : ((Timestamp) value).toInstant();
    }

    record Member(
        Long id,
        Long shop_id,
        String shop_name,
        String timezone,
        String display_name,
        String title,
        String bio,
        Integer experience,
        String level,
        String specialization,
        Boolean bookable,
        String status,
        Long version,
        boolean linked,
        boolean self
    ) {
        static Member from(Map<String, Object> row) {
            return new Member(
                (Long) row.get("id"),
                (Long) row.get("shop_id"),
                (String) row.get("shop_name"),
                (String) row.get("timezone"),
                (String) row.get("display_name"),
                (String) row.get("title"),
                (String) row.get("bio"),
                (Integer) row.get("experience"),
                (String) row.get("level"),
                (String) row.get("specialization"),
                (Boolean) row.get("bookable"),
                (String) row.get("status"),
                (Long) row.get("version"),
                row.get("user_id") != null,
                Boolean.TRUE.equals(row.get("self"))
            );
        }
    }

    record Invitation(UUID id, String email, String status, Instant expires_at, Long version,
                      boolean reissue_required, String delivery_status) {
        static Invitation from(Map<String, Object> row) {
            return new Invitation(
                (UUID) row.get("id"),
                (String) row.get("email"),
                (String) row.get("status"),
                time(row.get("expires_at")),
                (Long) row.get("version"),
                Boolean.TRUE.equals(row.get("reissue_required")),
                (String) row.get("delivery_status")
            );
        }
    }

    record Chair(
        Long id,
        Integer number,
        String name,
        String description,
        Long preferred_staff_id,
        String status,
        Long version
    ) {
        static Chair from(Map<String, Object> row) {
            return new Chair(
                (Long) row.get("id"),
                (Integer) row.get("number"),
                (String) row.get("name"),
                (String) row.get("description"),
                (Long) row.get("preferred_staff_id"),
                (String) row.get("status"),
                (Long) row.get("version")
            );
        }
    }

    record Block(Long id, Long chair_id, Instant starts, Instant ends, String reason, Long version) {
        static Block from(Map<String, Object> row) {
            return new Block(
                (Long) row.get("id"),
                (Long) row.get("chair_id"),
                time(row.get("starts")),
                time(row.get("ends")),
                (String) row.get("reason"),
                (Long) row.get("version")
            );
        }
    }

    record ServiceItem(
        Long id,
        String name,
        String description,
        String category,
        BigDecimal price,
        Integer duration,
        Integer buffer,
        Boolean featured,
        Integer display_order,
        Boolean has_image,
        String status,
        Long version
    ) {
        static ServiceItem from(Map<String, Object> row) {
            return new ServiceItem(
                (Long) row.get("id"),
                (String) row.get("name"),
                (String) row.get("description"),
                (String) row.get("category"),
                (BigDecimal) row.get("price"),
                (Integer) row.get("duration"),
                (Integer) row.get("buffer"),
                (Boolean) row.get("featured"),
                (Integer) row.get("display_order"),
                (Boolean) row.get("has_image"),
                (String) row.get("status"),
                (Long) row.get("version")
            );
        }
    }

    record Link(
        Long staff_id,
        Long service_id,
        BigDecimal custom_price,
        Integer custom_duration,
        Boolean active,
        Long version
    ) {
        static Link from(Map<String, Object> row) {
            return new Link(
                (Long) row.get("staff_id"),
                (Long) row.get("service_id"),
                (BigDecimal) row.get("custom_price"),
                (Integer) row.get("custom_duration"),
                (Boolean) row.get("active"),
                (Long) row.get("version")
            );
        }
    }

    record Leave(
        Long id,
        Long staff_id,
        Instant starts,
        Instant ends,
        String reason,
        String status,
        String comment,
        Instant reviewed_at,
        Long version
    ) {
        static Leave from(Map<String, Object> row) {
            return new Leave(
                (Long) row.get("id"),
                (Long) row.get("staff_id"),
                time(row.get("starts")),
                time(row.get("ends")),
                (String) row.get("reason"),
                (String) row.get("status"),
                (String) row.get("comment"),
                time(row.get("reviewed_at")),
                (Long) row.get("version")
            );
        }
    }

    record PublicService(
        Long id,
        String name,
        String description,
        String category,
        BigDecimal price,
        Integer duration,
        Integer buffer,
        Boolean featured,
        Boolean has_image,
        String unavailableReason
    ) {
        static PublicService from(Map<String, Object> row, String reason) {
            return new PublicService(
                (Long) row.get("id"),
                (String) row.get("name"),
                (String) row.get("description"),
                (String) row.get("category"),
                (BigDecimal) row.get("price"),
                (Integer) row.get("duration"),
                (Integer) row.get("buffer"),
                (Boolean) row.get("featured"),
                (Boolean) row.get("has_image"), reason
            );
        }
    }

    record PublicChair(Integer number, String name) {
        static PublicChair from(Map<String, Object> row) {
            return new PublicChair((Integer) row.get("number"), (String) row.get("name"));
        }
    }

    record PublicStaff(
        Long id,
        String display_name,
        String title,
        Integer experience,
        String level,
        String specialization, java.math.BigDecimal average, long votes,
        List<AssignmentService.Offer> services
    ) {
        static PublicStaff from(Map<String, Object> row, List<AssignmentService.Offer> services) {
            return new PublicStaff(
                (Long) row.get("id"),
                (String) row.get("display_name"),
                (String) row.get("title"),
                (Integer) row.get("experience"),
                (String) row.get("level"),
                (String) row.get("specialization"), (java.math.BigDecimal)row.get("average"),(long)row.get("votes"),
                services
            );
        }
    }
}
