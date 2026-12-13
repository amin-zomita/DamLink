package com.damlink.donor.security;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/** Accès à l'utilisateur connecté. */
@Component
public class CurrentUser {

    public String id() {                       // claim "sub" = identifiant Keycloak
        return jwt().getSubject();
    }

    // claim "preferred_username" (login Keycloak) ; peut être null
    public String username() {
        return jwt().getClaimAsString("preferred_username");
    }

    public boolean hasRole(String role) {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }

    private Jwt jwt() {
        return (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }
}
