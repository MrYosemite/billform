package gr.energy.billform.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

/**
 * Login and access failures as problem details with a code, like every other API error. Spring Security
 * stops these requests before they reach a controller, so the exception handler never sees them.
 */
@Component
public class SecurityProblems implements AuthenticationEntryPoint, AccessDeniedHandler, AuthenticationFailureHandler {

    private final ObjectMapper json;

    SecurityProblems(ObjectMapper json) {
        this.json = Objects.requireNonNull(json, "json");
    }

    /** Not logged in, or the session expired. */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e) throws IOException {
        write(response, HttpStatus.UNAUTHORIZED, "Login required", "Log in to use the app.", "LOGIN_REQUIRED");
    }

    /**
     * A locked user gets the same answer as a wrong password. Only the configured usernames are ever
     * locked, so a separate "locked" answer would tell a guesser which usernames exist. The message
     * names the lock instead, so a user who is locked out knows to wait.
     */
    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        write(response, HttpStatus.UNAUTHORIZED, "Login failed",
                "Wrong username or password. After 5 failed attempts, logging in is locked for 5 minutes.", "LOGIN_FAILED");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e) throws IOException {
        if (e instanceof CsrfException) {
            write(response, HttpStatus.FORBIDDEN, "Page out of date", "The security token is missing or out of date. Reload the page.",
                    "CSRF_TOKEN_INVALID");
        } else {
            write(response, HttpStatus.FORBIDDEN, "Not allowed", "Your role does not allow this.", "FORBIDDEN");
        }
    }

    private void write(HttpServletResponse response, HttpStatus status, String title, String detail, String code) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setProperty(ApiExceptionHandler.CODE, code);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), problem);
    }
}
