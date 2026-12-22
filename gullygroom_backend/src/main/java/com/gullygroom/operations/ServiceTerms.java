package com.gullygroom.operations;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Snapshot inputs for the future booking domain. All money is INR. */
public record ServiceTerms(BigDecimal price, int duration, int buffer) {
    public static ServiceTerms resolve(
        BigDecimal base,
        int minutes,
        int buffer,
        BigDecimal override,
        Integer customMinutes
    ) {
        return new ServiceTerms(
            override == null ? base : override,
            customMinutes == null ? minutes : customMinutes,
            buffer
        );
    }

    public int resourceMinutes() {
        return duration + buffer;
    }

    public Instant completion(Instant start) {
        return start.plus(duration, ChronoUnit.MINUTES);
    }

    public Instant release(Instant start) {
        return start.plus(resourceMinutes(), ChronoUnit.MINUTES);
    }
}
