package gr.energy.billform.config;

import gr.energy.billform.web.SecurityProblems;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Login on the app's own page, two roles, and CSRF protection. The app handles personal data, so every
 * page and endpoint but the login page needs a login; the submissions list, which shows all of it, needs
 * ADMIN. The API answers 401 and 403 as problem details; a page request goes to the login page instead.
 */
@Configuration
@ConditionalOnWebApplication
class SecurityConfig {

    static final String ADMIN = "ADMIN";
    static final String OPERATOR = "OPERATOR";
    private static final String LOGIN_PAGE = "/login.html";
    static final int MIN_PASSWORD_LENGTH = 12;
    private static final int BCRYPT_MAX_BYTES = 72;
    private static final int MAX_FAILED_LOGINS = 5;
    private static final Duration LOCK_AFTER_FAILURES = Duration.ofMinutes(5);
    /**
     * A second line of defence for pages that show personal data: only the app's own scripts and styles
     * run, no inline script, and nothing may frame the app. The bill viewer shows the user's own file
     * from a blob: URL, as an image or, for a PDF, in a frame.
     */
    static final String CONTENT_SECURITY_POLICY = "default-src 'self'; img-src 'self' blob: data:; frame-src blob:; "
            + "object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'";

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityProblems problems) throws Exception {
        http.authorizeHttpRequests(requests -> requests
                        .requestMatchers(LOGIN_PAGE, "/login.js", "/i18n.js", "/theme.js", "/app.js", "/styles.css", "/favicon.ico", "/error").permitAll()
                        // Operators may submit; anything else on submissions (GET, HEAD, ...) is the admin list.
                        .requestMatchers(HttpMethod.POST, "/api/submissions").hasAnyRole(OPERATOR, ADMIN)
                        .requestMatchers("/api/submissions", "/api/submissions/**").hasRole(ADMIN)
                        .anyRequest().hasAnyRole(OPERATOR, ADMIN))
                // The token travels in a cookie the page's script reads and sends back in the X-XSRF-TOKEN header.
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY)))
                // The login page posts with fetch, so success and failure are status codes, not redirects.
                .formLogin(login -> login
                        .loginPage(LOGIN_PAGE)
                        .loginProcessingUrl("/login")
                        .successHandler((request, response, authentication) -> response.setStatus(HttpStatus.NO_CONTENT.value()))
                        .failureHandler(problems))
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .exceptionHandling(errors -> errors
                        .defaultAuthenticationEntryPointFor(problems, PathPatternRequestMatcher.withDefaults().matcher("/api/**"))
                        .defaultAuthenticationEntryPointFor(new LoginUrlAuthenticationEntryPoint(LOGIN_PAGE),
                                request -> true)
                        .accessDeniedHandler(problems));
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    LoginAttempts loginAttempts(LoginProperties users) {
        return new LoginAttempts(Set.of(users.admin().username(), users.operator().username()),
                MAX_FAILED_LOGINS, LOCK_AFTER_FAILURES, Clock.systemUTC());
    }

    /**
     * Kept in memory as BCrypt hashes. The admin can also do everything an operator can. A user with too
     * many failed logins is answered as locked, before the password is checked.
     */
    @Bean
    UserDetailsService users(LoginProperties users, PasswordEncoder encoder, LoginAttempts attempts) {
        return lockable(new InMemoryUserDetailsManager(
                user(users.admin(), "BILLFORM_ADMIN_PASSWORD", encoder, ADMIN, OPERATOR),
                user(users.operator(), "BILLFORM_OPERATOR_PASSWORD", encoder, OPERATOR)), attempts);
    }

    static UserDetailsService lockable(UserDetailsService users, LoginAttempts attempts) {
        return username -> {
            UserDetails user = users.loadUserByUsername(username);
            return attempts.isLocked(username) ? User.withUserDetails(user).accountLocked(true).build() : user;
        };
    }

    private static UserDetails user(LoginProperties.Account account, String variable, PasswordEncoder encoder, String... roles) {
        String password = account.password();
        checkPassword(variable, password);
        if (password == null || password.isBlank()) {
            password = randomPassword();
            log.warn("{} is not set: user '{}' gets the generated password {} (for the demo only; set it in .env)",
                    variable, account.username(), password);
        }
        return User.withUsername(account.username()).password(encoder.encode(password)).roles(roles).build();
    }

    /** Spring Security creates the token only when asked; asking on every request writes the cookie. */
    private static final class CsrfCookieFilter extends OncePerRequestFilter {

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (token != null) {
                token.getToken();
            }
            chain.doFilter(request, response);
        }
    }

    /** A configured password must be long enough to resist guessing, and short enough for BCrypt. */
    static void checkPassword(String variable, String password) {
        if (password == null || password.isBlank()) {
            return;
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(variable + " is too short: use at least " + MIN_PASSWORD_LENGTH
                    + " characters, or leave it empty to have one generated");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new IllegalStateException(variable + " is too long: BCrypt uses at most " + BCRYPT_MAX_BYTES
                    + " bytes (a Greek letter takes two)");
        }
    }

    private static String randomPassword() {
        byte[] bytes = new byte[15];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
