package gr.energy.billform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

class LoginAttemptsTest {

    private static final String PASSWORD = "operator-test-password";

    private Instant now = Instant.parse("2026-12-12T10:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };
    private final LoginAttempts attempts = new LoginAttempts(Set.of("operator"), 5, Duration.ofMinutes(5), clock);

    @Test
    void fiveWrongPasswordsLockTheUserForFiveMinutes() {
        for (int i = 0; i < 4; i++) {
            attempts.failed("operator");
        }
        assertThat(attempts.isLocked("operator")).isFalse();

        attempts.failed("operator");
        assertThat(attempts.isLocked("operator")).isTrue();

        now = now.plus(Duration.ofMinutes(5));
        assertThat(attempts.isLocked("operator")).isFalse();
    }

    @Test
    void aSuccessfulLoginStartsTheCountAgain() {
        for (int i = 0; i < 4; i++) {
            attempts.failed("operator");
        }
        attempts.succeeded("operator");
        attempts.failed("operator");

        assertThat(attempts.isLocked("operator")).isFalse();
    }

    @Test
    void madeUpUsernamesAreNotCounted() {
        for (int i = 0; i < 10; i++) {
            attempts.failed("nobody");
        }
        assertThat(attempts.isLocked("nobody")).isFalse();
    }

    @Test
    void aLockedUserIsRefusedEvenWithTheRightPassword() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(SecurityConfig.lockable(new InMemoryUserDetailsManager(
                User.withUsername("operator").password(encoder.encode(PASSWORD)).roles("OPERATOR").build()), attempts));
        provider.setPasswordEncoder(encoder);
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> provider.authenticate(new UsernamePasswordAuthenticationToken("operator", "wrong")))
                    .isInstanceOf(BadCredentialsException.class);
            attempts.failed("operator");
        }

        assertThatThrownBy(() -> provider.authenticate(new UsernamePasswordAuthenticationToken("operator", PASSWORD)))
                .isInstanceOf(LockedException.class);
    }

    @Test
    void aConfiguredPasswordNeedsTwelveCharactersAndAtMost72Bytes() {
        assertThatIllegalStateException().isThrownBy(() -> SecurityConfig.checkPassword("BILLFORM_OPERATOR_PASSWORD", "operator123"))
                .withMessageContaining("BILLFORM_OPERATOR_PASSWORD is too short");
        assertThatIllegalStateException().isThrownBy(() -> SecurityConfig.checkPassword("BILLFORM_ADMIN_PASSWORD", "α".repeat(37)))
                .withMessageContaining("too long");
        assertThatNoException().isThrownBy(() -> SecurityConfig.checkPassword("BILLFORM_ADMIN_PASSWORD", "twelve-chars"));
        assertThatNoException().isThrownBy(() -> SecurityConfig.checkPassword("BILLFORM_ADMIN_PASSWORD", ""));
    }
}
