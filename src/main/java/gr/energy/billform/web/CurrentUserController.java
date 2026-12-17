package gr.energy.billform.web;

import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Who is logged in, so the page can show the username and offer the submissions view only to an admin. */
@RestController
class CurrentUserController {

    record CurrentUser(String username, List<String> roles) {
    }

    private static final String ROLE_PREFIX = "ROLE_";

    @GetMapping("/api/me")
    CurrentUser me(Authentication user) {
        return new CurrentUser(user.getName(), user.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(name -> name.startsWith(ROLE_PREFIX))
                .map(name -> name.substring(ROLE_PREFIX.length()))
                .sorted()
                .toList());
    }
}
