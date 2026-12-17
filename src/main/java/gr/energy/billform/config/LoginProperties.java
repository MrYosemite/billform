package gr.energy.billform.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The two users, from environment variables (BILLFORM_ADMIN_USER, BILLFORM_ADMIN_PASSWORD and the same
 * for the operator), never from code or committed config. A missing password is generated at startup.
 */
@Validated
@ConfigurationProperties("app.users")
record LoginProperties(@NotNull @Valid Account admin, @NotNull @Valid Account operator) {

    /** @param password empty when the environment variable is not set */
    record Account(@NotBlank String username, String password) {
    }
}
