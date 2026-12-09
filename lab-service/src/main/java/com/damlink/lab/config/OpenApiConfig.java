package com.damlink.lab.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Bouton « Authorize » de Swagger UI : on colle le jeton JWT Keycloak. */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI labOpenApi() {
        return new OpenAPI()
                .info(new Info().title("DamLink - Lab Service (MS3)")
                        .description("Résultats des tests de chaque poche et décision : qualifiée ou rejetée")
                        .version("1.0.0"))
                .components(new Components().addSecuritySchemes("bearer-jwt",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer-jwt"));
    }
}
