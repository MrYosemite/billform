package gr.energy.billform.config;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;

/**
 * Slows down password guessing: after {@code maxFailures} wrong passwords in a row, a user is locked for
 * {@code lockFor}. Only the configured usernames are counted, so made-up names cannot fill the memory.
 * A lock also keeps the real user out for that time; with a few minutes, that is the accepted cost.
 */
final class LoginAttempts {

    private record Failures(int count, Instant lockedUntil) {
    }

    private final Set<String> usernames;
    private final int maxFailures;
    private final Duration lockFor;
    private final Clock clock;
    private final Map<String, Failures> failures = new ConcurrentHashMap<>();

    LoginAttempts(Set<String> usernames, int maxFailures, Duration lockFor, Clock clock) {
        this.usernames = Set.copyOf(usernames);
        this.maxFailures = maxFailures;
        this.lockFor = Objects.requireNonNull(lockFor, "lockFor");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    boolean isLocked(String username) {
        Failures current = failures.get(username);
        return current != null && current.lockedUntil() != null && clock.instant().isBefore(current.lockedUntil());
    }

    void failed(String username) {
        if (!usernames.contains(username)) {
            return;
        }
        failures.compute(username, (name, current) -> {
            int count = (current == null || current.lockedUntil() != null ? 0 : current.count()) + 1;
            return count >= maxFailures ? new Failures(0, clock.instant().plus(lockFor)) : new Failures(count, null);
        });
    }

    void succeeded(String username) {
        failures.remove(username);
    }

    /** Spring Security publishes these after each login attempt. */
    @EventListener
    void onFailure(AuthenticationFailureBadCredentialsEvent event) {
        failed(event.getAuthentication().getName());
    }

    @EventListener
    void onSuccess(AuthenticationSuccessEvent event) {
        succeeded(event.getAuthentication().getName());
    }
}
