package com.damlink.stock.security;

import com.damlink.stock.exception.ForbiddenOperationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** Accès à l'utilisateur connecté (jeton Keycloak), à injecter dans les services. */
@Component
public class CurrentUser {

    /** Acteur des mouvements faits sans utilisateur (tâche planifiée, démarrage). */
    public static final String SYSTEM = "system";

    private static final String ROLE_PREFIX = "ROLE_";

    /** Claim "sub" = identifiant Keycloak de l'utilisateur. */
    public String id() {
        return jwt().getSubject();
    }

    /** Claim "preferred_username" (donor1, admin1...). */
    public String username() {
        return jwt().getClaimAsString("preferred_username");
    }

    /** Claim "hospital_id" (mapper Keycloak), présent seulement pour les comptes HOSPITAL. */
    public Optional<Long> hospitalId() {
        Object value = jwt().getClaims().get("hospital_id");
        return value == null ? Optional.empty() : Optional.of(Long.valueOf(value.toString()));
    }

    /** hospital_id obligatoire : 403 HOSPITAL_CLAIM_MISSING s'il manque (contrat §4). */
    public Long requireHospitalId() {
        return hospitalId().orElseThrow(() -> new ForbiddenOperationException(
                ForbiddenOperationException.HOSPITAL_CLAIM_MISSING, "Le jeton ne porte pas le claim hospital_id"));
    }

    /** sub de l'utilisateur, ou "system" hors requête authentifiée (tâche planifiée, démarrage). */
    public String actor() {
        Authentication authentication = authentication();
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt && jwt.getSubject() != null) {
            return jwt.getSubject();
        }
        return SYSTEM;
    }

    public boolean hasRole(String role) {
        Authentication authentication = authentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals(ROLE_PREFIX + role));
    }

    /** Rôles de realm sans le préfixe ROLE_ (DONOR, ADMIN...). */
    public List<String> roles() {
        return authentication().getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith(ROLE_PREFIX))
                .map(a -> a.substring(ROLE_PREFIX.length()))
                .sorted()
                .toList();
    }

    private Authentication authentication() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    private Jwt jwt() {
        return (Jwt) authentication().getPrincipal();
    }
}
