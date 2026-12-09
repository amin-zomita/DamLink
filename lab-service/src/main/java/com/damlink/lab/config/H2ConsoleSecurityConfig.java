package com.damlink.lab.config;

import org.springframework.boot.autoconfigure.security.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Console H2, profil dev uniquement. Chaîne dédiée à /h2-console/** : le reste de l'API
 * garde la chaîne principale (jeton JWT obligatoire). La console s'affiche dans des
 * frames, d'où frameOptions en same-origin ; elle a son propre formulaire de connexion.
 */
@Configuration
@Profile("dev")
public class H2ConsoleSecurityConfig {

    @Bean
    @Order(1)
    SecurityFilterChain h2ConsoleFilterChain(HttpSecurity http) throws Exception {
        http
                // La console H2 est un servlet à part (hors Spring MVC) : PathRequest sait la reconnaître
                .securityMatcher(PathRequest.toH2Console())
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));
        return http.build();
    }
}
