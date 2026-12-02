
package com.example.webhook_relay.controller;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Exposes security-related display attributes to the operations UI.
 */
@ControllerAdvice(assignableTypes = DeliveryUiController.class)
public class UiSecurityAdvice {

    private final Environment environment;

    public UiSecurityAdvice(Environment environment) {
        this.environment = environment;
    }

    @ModelAttribute("productionMode")
    public boolean productionMode() {
        return environment.acceptsProfiles(Profiles.of("prod"));
    }

    @ModelAttribute("adminAuthenticated")
    public boolean adminAuthenticated() {
        Authentication authentication =
                SecurityContextHolder.getContext()
                        .getAuthentication();

        return authentication != null
                && authentication.isAuthenticated()
                && authentication.getAuthorities().stream()
                .anyMatch(authority ->
                        "ROLE_ADMIN".equals(authority.getAuthority())
                );
    }

    @ModelAttribute("canReplay")
    public boolean canReplay() {
        return !productionMode() || adminAuthenticated();
    }
}
