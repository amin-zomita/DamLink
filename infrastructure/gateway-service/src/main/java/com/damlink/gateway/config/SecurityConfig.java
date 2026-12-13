package com.damlink.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * Première barrière de sécurité (guide §10.3) : toute requête vers /api/** doit porter
 * un jeton Keycloak valide, sinon 401. Aucune règle de rôle ici : chaque service
 * revalide le jeton et applique ses propres @PreAuthorize (défense en profondeur).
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
                        .pathMatchers("/actuator/**").permitAll()
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }
}
