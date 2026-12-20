package com.damlink.template.controller;

import com.damlink.template.config.TemplateProperties;
import com.damlink.template.dto.PingResponse;
import com.damlink.template.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Vérification de bout en bout : jeton lu (sub, rôles, hospital_id) et paramètre du Config Server. */
@RestController
@RequestMapping("/api/v1/template/ping")
@Tag(name = "Ping", description = "Vérification du jeton et du Config Server")
public class PingController {

    private final CurrentUser currentUser;
    private final TemplateProperties properties;

    public PingController(CurrentUser currentUser, TemplateProperties properties) {
        this.currentUser = currentUser;
        this.properties = properties;
    }

    @Operation(summary = "Qui suis-je, et quel message vient du Config Server")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Utilisateur connecté et message"),
            @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide")})
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public PingResponse ping() {
        return new PingResponse(currentUser.id(), currentUser.username(), currentUser.roles(),
                currentUser.hospitalId().orElse(null), properties.pingMessage());
    }
}
