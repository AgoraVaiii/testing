package com.clinic.api.staff;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * In-memory failed-login limiter keyed by lowercase username. After {@value #MAX_FAILURES} failures
 * inside {@link #WINDOW}, further attempts for that username are rejected for {@link #LOCKOUT}.
 * State is per backend instance and is cleared on restart.
 */
@Component
public class LoginAttemptLimiter {
    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);
    static final Duration LOCKOUT = Duration.ofMinutes(15);

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginAttemptLimiter() { this(Clock.systemUTC()); }
    LoginAttemptLimiter(Clock clock) { this.clock = clock; }

    public boolean isLocked(String username) {
        Attempts entry = attempts.get(username);
        if (entry == null) return false;
        synchronized (entry) {
            return entry.lockedUntil != null && clock.instant().isBefore(entry.lockedUntil);
        }
    }

    public void recordFailure(String username) {
        Instant now = clock.instant();
        Attempts entry = attempts.computeIfAbsent(username, key -> new Attempts());
        synchronized (entry) {
            if (entry.lockedUntil != null && !now.isBefore(entry.lockedUntil)) entry.lockedUntil = null;
            entry.failures.addLast(now);
            while (!entry.failures.isEmpty() && entry.failures.peekFirst().isBefore(now.minus(WINDOW))) entry.failures.removeFirst();
            if (entry.failures.size() >= MAX_FAILURES) {
                entry.lockedUntil = now.plus(LOCKOUT);
                entry.failures.clear();
            }
        }
        prune(now);
    }

    public void reset(String username) { attempts.remove(username); }

    /** Drops idle entries so unknown usernames cannot grow the map without bound. */
    private void prune(Instant now) {
        if (attempts.size() < 1000) return;
        attempts.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                Attempts a = e.getValue();
                boolean locked = a.lockedUntil != null && now.isBefore(a.lockedUntil);
                boolean recent = !a.failures.isEmpty() && a.failures.peekLast().isAfter(now.minus(WINDOW));
                return !locked && !recent;
            }
        });
    }

    private static final class Attempts {
        private final Deque<Instant> failures = new ArrayDeque<>();
        private Instant lockedUntil;
    }
}
