package com.gullygroom.shop;

import com.gullygroom.common.exception.BusinessRuleException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Validates weekly business hours and rejects overnight or overlapping intervals.
 */
@Component
public class BusinessHoursValidator {

    public void validate(List<ShopDtos.DayBusinessHoursDto> days) {
        if (days == null || days.isEmpty()) {
            throw new BusinessRuleException("Business hours must include at least one day.");
        }
        Set<Integer> seenDays = new HashSet<>();
        for (ShopDtos.DayBusinessHoursDto day : days) {
            if (!seenDays.add(day.dayOfWeek())) {
                throw new BusinessRuleException("Duplicate dayOfWeek: " + day.dayOfWeek());
            }
            List<ShopDtos.BusinessIntervalDto> intervals = day.intervals() != null
                    ? day.intervals()
                    : List.of();
            if (day.closed()) {
                if (!intervals.isEmpty()) {
                    throw new BusinessRuleException(
                            "Closed day " + day.dayOfWeek() + " must not contain opening intervals.");
                }
                continue;
            }
            if (intervals.isEmpty()) {
                throw new BusinessRuleException(
                        "Open day " + day.dayOfWeek() + " must define at least one opening interval.");
            }
            List<ShopDtos.BusinessIntervalDto> sorted = intervals.stream()
                    .sorted(Comparator.comparing(ShopDtos.BusinessIntervalDto::startTime))
                    .toList();
            for (int i = 0; i < sorted.size(); i++) {
                ShopDtos.BusinessIntervalDto curr = sorted.get(i);
                if (!curr.startTime().isBefore(curr.endTime())) {
                    throw new BusinessRuleException(
                            "Opening startTime must be strictly before endTime (overnight schedules are not supported).");
                }
                if (i > 0 && sorted.get(i - 1).endTime().isAfter(curr.startTime())) {
                    throw new BusinessRuleException(
                            "Overlapping business hour intervals on day " + day.dayOfWeek() + ".");
                }
            }
        }
    }
}
