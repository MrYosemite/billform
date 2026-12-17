package gr.energy.billform.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;

class SecurityProblemsTest {

    private final SecurityProblems problems = new SecurityProblems(new ObjectMapper());

    @Test
    void aLockedUserGetsTheSameAnswerAsAWrongPassword() throws Exception {
        MockHttpServletResponse locked = failedLogin(new LockedException("locked"));
        MockHttpServletResponse wrong = failedLogin(new BadCredentialsException("bad"));

        assertThat(locked.getStatus()).isEqualTo(401).isEqualTo(wrong.getStatus());
        assertThat(locked.getContentAsString()).contains("\"code\":\"LOGIN_FAILED\"").isEqualTo(wrong.getContentAsString());
    }

    private MockHttpServletResponse failedLogin(AuthenticationException e) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        problems.onAuthenticationFailure(new MockHttpServletRequest(), response, e);
        return response;
    }
}
