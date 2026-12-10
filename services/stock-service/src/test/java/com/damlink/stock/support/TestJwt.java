package com.damlink.stock.support;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/** Jetons de test (spring-security-test jwt()) : rôle de realm, claim hospital_id en nombre ou en chaîne. */
public final class TestJwt {

    private TestJwt() {
    }

    /** Jeton avec un seul rôle de realm, sans claim hospital_id. */
    public static RequestPostProcessor as(String role) {
        return jwt().jwt(j -> j.subject("user-" + role)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    /** HOSPITAL avec hospital_id en nombre (forme émise par le mapper Keycloak, type long). */
    public static RequestPostProcessor hospital(long hospitalId) {
        return jwt().jwt(j -> j.subject("hospital-sub-" + hospitalId).claim("hospital_id", hospitalId))
                .authorities(new SimpleGrantedAuthority("ROLE_HOSPITAL"));
    }

    /** HOSPITAL avec hospital_id en chaîne ("1"). */
    public static RequestPostProcessor hospitalAsString(String hospitalId) {
        return jwt().jwt(j -> j.subject("hospital-sub-" + hospitalId).claim("hospital_id", hospitalId))
                .authorities(new SimpleGrantedAuthority("ROLE_HOSPITAL"));
    }
}
