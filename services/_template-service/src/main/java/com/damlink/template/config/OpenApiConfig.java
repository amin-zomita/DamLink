package com.damlink.template.config;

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

    private static final String BEARER = "bearer-jwt";

    @Bean
    OpenAPI templateOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("DamLink - Template Service API")
                        .version("v1")
                        .description("Modèle de microservice DamLink. Jeton Keycloak (realm damlink) requis."))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
