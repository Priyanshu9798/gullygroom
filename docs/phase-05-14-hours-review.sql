-- Historical review only. Run with a read-only role and bound the scope if needed.
-- A historical writer on an India-time JVM could persist 09:00 as 03:30.
-- A match can also represent legitimate partial coverage. Never bulk-adjust these rows.
BEGIN TRANSACTION READ ONLY;
SET LOCAL statement_timeout = '15s';
WITH hours AS (
    SELECT h.shop_id, h.day_of_week, i.id AS interval_id,
           i.start_time AS stored_open, i.end_time AS stored_close,
           i.start_time + interval '5 hours 30 minutes' AS candidate_open,
           i.end_time + interval '5 hours 30 minutes' AS candidate_close
    FROM shop_business_hours h
    JOIN shop_business_intervals i ON i.business_hour_id = h.id
    JOIN shop_addresses a ON a.shop_id = h.shop_id
    WHERE NOT h.closed AND a.timezone IN ('Asia/Kolkata', 'Asia/Calcutta')
    -- Optional scope before execution: AND h.shop_id = <approved numeric salon id>
), evidence AS (
    SELECT h.*, shifts.weekly_count, shifts.matches_stored, shifts.matches_candidate
    FROM hours h
    CROSS JOIN LATERAL (
        SELECT count(*) AS weekly_count,
               count(*) FILTER (WHERE w.starts = h.stored_open AND w.ends = h.stored_close) AS matches_stored,
               count(*) FILTER (WHERE w.starts = h.candidate_open AND w.ends = h.candidate_close) AS matches_candidate
        FROM staff_windows w
        WHERE w.shop_id = h.shop_id AND w.weekday = h.day_of_week
          AND w.kind = 'SHIFT' AND w.work_date IS NULL
    ) shifts
)
SELECT *, CASE WHEN matches_candidate > 0 THEN 'weekly shift matches +05:30 candidate'
               ELSE 'early open, weak signal only' END AS review_reason
FROM evidence
WHERE matches_stored = 0 AND candidate_open < candidate_close
  AND (matches_candidate > 0 OR stored_open < time '06:00')
ORDER BY shop_id, day_of_week, stored_open;
ROLLBACK;
