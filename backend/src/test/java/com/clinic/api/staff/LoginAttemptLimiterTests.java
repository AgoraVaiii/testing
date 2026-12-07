package com.clinic.api.staff;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class LoginAttemptLimiterTests {
    private final MutableClock clock = new MutableClock();
    private final LoginAttemptLimiter limiter = new LoginAttemptLimiter(clock);

    @Test
    void locksAfterFiveFailuresWithinWindowAndUnlocksAfterFifteenMinutes() {
        for (int i = 0; i < 4; i++) limiter.recordFailure("nurse");
        assertThat(limiter.isLocked("nurse")).isFalse();
        limiter.recordFailure("nurse");
        assertThat(limiter.isLocked("nurse")).isTrue();
        assertThat(limiter.isLocked("other")).isFalse();

        clock.advance(Duration.ofMinutes(14));
        assertThat(limiter.isLocked("nurse")).isTrue();
        clock.advance(Duration.ofMinutes(1));
        assertThat(limiter.isLocked("nurse")).isFalse();
    }

    @Test
    void failuresOlderThanTheWindowDoNotCount() {
        for (int i = 0; i < 4; i++) limiter.recordFailure("nurse");
        clock.advance(Duration.ofMinutes(16));
        limiter.recordFailure("nurse");
        assertThat(limiter.isLocked("nurse")).isFalse();
    }

    @Test
    void successfulLoginClearsFailures() {
        for (int i = 0; i < 4; i++) limiter.recordFailure("nurse");
        limiter.reset("nurse");
        limiter.recordFailure("nurse");
        assertThat(limiter.isLocked("nurse")).isFalse();
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");
        void advance(Duration duration) { now = now.plus(duration); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
