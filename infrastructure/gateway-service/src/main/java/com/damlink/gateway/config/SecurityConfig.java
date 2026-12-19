package com.damlink.gateway.config;

import com.damlink.gateway.security.KeycloakRealmRoleConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * Première barrière de sécurité (guide §10.3) : toute requête vers /api/** doit porter
 * un jeton Keycloak valide, sinon 401. Aucune règle de rôle sur l'API : chaque service
 * revalide le jeton et applique ses propres @PreAuthorize (défense en profondeur).
 * Seul l'Actuator de la Gateway est filtré par rôle : health et info publics, le reste ADMIN.
 * <p>
 * La Gateway est réactive : on déclare un {@link SecurityWebFilterChain}, pas un SecurityFilterChain Servlet.
 * L'en-tête Authorization n'est jamais retiré : il est relayé tel quel aux services.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchange -> exchange
                        // Préflight CORS du front Angular : jamais de jeton sur une requête OPTIONS
                        .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .pathMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        // Tout autre endpoint Actuator exposé (gateway, metrics) : rôle ADMIN
                        .pathMatchers("/actuator/**").hasRole("ADMIN")
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt ->
                        jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .build();
    }

    /** Version réactive du convertisseur des services : rôles de realm Keycloak en ROLE_xxx. */
    private static ReactiveJwtAuthenticationConverterAdapter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoleConverter());
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }
}
