package com.damlink.transfusion.support;

import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Fabrique de Jwt de test (forme Keycloak : realm_access.roles, hospital_id). Aucun vrai jeton. */
public final class TestJwts {

    private TestJwts() {
    }

    public static Jwt jwt(String tokenValue, String sub, String role, Long hospitalId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", sub);
        claims.put("preferred_username", sub);
        claims.put("realm_access", Map.of("roles", List.of(role)));
        if (hospitalId != null) {
            claims.put("hospital_id", hospitalId);
        }
        Instant now = Instant.now();
        return new Jwt(tokenValue, now, now.plusSeconds(300), Map.of("alg", "none"), claims);
    }
}
