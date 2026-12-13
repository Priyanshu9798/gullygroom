package com.gullygroom.shop;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gullygroom.common.exception.BusinessRuleException;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class BusinessHoursValidatorTest {

    private final BusinessHoursValidator validator = new BusinessHoursValidator();

    @Test
    void acceptsClosedDayAndSeparatedIntervals() {
        assertDoesNotThrow(() -> validator.validate(List.of(
                new ShopDtos.DayBusinessHoursDto(1, false, List.of(
                        new ShopDtos.BusinessIntervalDto(LocalTime.of(9, 0), LocalTime.of(13, 0)),
                        new ShopDtos.BusinessIntervalDto(LocalTime.of(14, 0), LocalTime.of(20, 0))
                )),
                new ShopDtos.DayBusinessHoursDto(7, true, List.of())
        )));
    }

    @Test
    void rejectsOverlappingIntervals() {
        assertThrows(BusinessRuleException.class, () -> validator.validate(List.of(
                new ShopDtos.DayBusinessHoursDto(1, false, List.of(
                        new ShopDtos.BusinessIntervalDto(LocalTime.of(9, 0), LocalTime.of(14, 0)),
                        new ShopDtos.BusinessIntervalDto(LocalTime.of(13, 0), LocalTime.of(20, 0))
                ))
        )));
    }

    @Test
    void rejectsOvernightInterval() {
        assertThrows(BusinessRuleException.class, () -> validator.validate(List.of(
                new ShopDtos.DayBusinessHoursDto(1, false, List.of(
                        new ShopDtos.BusinessIntervalDto(LocalTime.of(20, 0), LocalTime.of(2, 0))
                ))
        )));
    }

    @Test
    void rejectsClosedDayWithIntervalsAndOpenDayWithoutIntervals() {
        assertThrows(BusinessRuleException.class, () -> validator.validate(List.of(
                new ShopDtos.DayBusinessHoursDto(1, true, List.of(
                        new ShopDtos.BusinessIntervalDto(LocalTime.of(9, 0), LocalTime.of(12, 0))
                ))
        )));
        assertThrows(BusinessRuleException.class, () -> validator.validate(List.of(
                new ShopDtos.DayBusinessHoursDto(1, false, List.of())
        )));
    }

    @Test
    void rejectsDuplicateDays() {
        assertThrows(BusinessRuleException.class, () -> validator.validate(List.of(
                new ShopDtos.DayBusinessHoursDto(1, true, List.of()),
                new ShopDtos.DayBusinessHoursDto(1, false, List.of(
                        new ShopDtos.BusinessIntervalDto(LocalTime.of(9, 0), LocalTime.of(17, 0))
                ))
        )));
    }
}
