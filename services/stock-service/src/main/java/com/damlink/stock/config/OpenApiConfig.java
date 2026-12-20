package com.damlink.stock.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI (/swagger-ui.html) : schéma bearer JWT appliqué à toute l'API, d'où le bouton
 * « Authorize » (coller un jeton Keycloak obtenu avec damlink-postman).
 */
@Configuration
public class OpenApiConfig {

    /** Nom du schéma bearer, repris par @SecurityRequirement sur chaque contrôleur. */
    public static final String BEARER = "bearer-jwt";

    @Bean
    OpenAPI stockOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("DamLink - Stock Service API (MS4)")
                        .version("v1")
                        .description("Inventaire des produits sanguins, commandes des hôpitaux, réservation FEFO. Jeton Keycloak (realm damlink) requis."))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
