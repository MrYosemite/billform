package gr.energy.billform.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Controller tests run as a logged-in admin with a valid CSRF token, so they test the controller; the
 * login and role rules are tested over HTTP against the running app, in BillFormApiTest.
 */
@TestConfiguration
class SignedIn {

    static final String USERNAME = "test-admin";

    @Bean
    MockMvcBuilderCustomizer signedIn() {
        return builder -> builder.defaultRequest(get("/").with(user(USERNAME).roles("ADMIN", "OPERATOR")).with(csrf()));
    }
}
