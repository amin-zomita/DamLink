package com.damlink.geo.controller;

import com.damlink.geo.domain.AlertStatus;
import com.damlink.geo.dto.AlertDetailResponse;
import com.damlink.geo.dto.AlertResponse;
import com.damlink.geo.dto.AlertStatusUpdateRequest;
import com.damlink.geo.dto.MyAlertResponse;
import com.damlink.geo.service.AlertService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Alertes d'urgence (contrat §4). Autorisation par rôle sur chaque méthode (@PreAuthorize, rôles de
 * realm Keycloak) ; le contrôle de propriété de /me est fait dans {@link AlertService#myAlerts()}.
 * Pas de @Validated sur la classe : les contraintes des @RequestParam sont vérifiées par la
 * validation intégrée de Spring MVC (HandlerMethodValidationException → 400 VALIDATION_ERROR,
 * contrat §5).
 */
@RestController
@RequestMapping("/api/v1/geo/alerts")
@Tag(name = "Alertes d'urgence", description = "Alertes créées sur stock.level.critical (MS4), consultation et clôture")
@ApiResponse(responseCode = "401", description = "Jeton absent, expiré ou invalide")
@ApiResponse(responseCode = "403", description = "Rôle non autorisé pour cet endpoint")
public class AlertController {

    private final AlertService alertService;

    public AlertController(AlertService alertService) {
        this.alertService = alertService;
    }

    /** Tri createdAt décroissant (puis id), 20 par page par défaut, 100 au plus. */
    @PreAuthorize("hasAnyRole('STOCK_MANAGER','ADMIN','COLLECTION_AGENT')")
    @GetMapping
    @Operation(summary = "Lister les alertes",
            description = "Page d'alertes, plus récentes d'abord ; filtre facultatif sur le statut. "
                    + "Rôles : STOCK_MANAGER, COLLECTION_AGENT, ADMIN.")
    @ApiResponse(responseCode = "200", description = "Page d'alertes (format content + page)")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR : statut inconnu, page < 0 ou size hors 1..100")
    public Page<AlertResponse> list(@Parameter(description = "OPEN ou CLOSED ; toutes si absent")
                                    @RequestParam(required = false) AlertStatus status,
                                    @RequestParam(defaultValue = "0") @Min(0) int page,
                                    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        return alertService.list(status, pageable);
    }

    /** Déclaré avant /{id} ; {id} est typé Long, « me » n'y est donc jamais confondu. */
    @PreAuthorize("hasRole('DONOR')")
    @GetMapping("/me")
    @Operation(summary = "Mes alertes (donneur)",
            description = "Alertes OPEN dont le donneur connecté est destinataire, identifié par le claim "
                    + "preferred_username du jeton (aucun paramètre). Liste vide si aucune. Rôle : DONOR.")
    @ApiResponse(responseCode = "200", description = "Liste des alertes du donneur (éventuellement vide)")
    public List<MyAlertResponse> myAlerts() {
        return alertService.myAlerts();
    }

    @PreAuthorize("hasAnyRole('STOCK_MANAGER','ADMIN','COLLECTION_AGENT')")
    @GetMapping("/{id}")
    @Operation(summary = "Détail d'une alerte",
            description = "Alerte et destinataires triés par distance. Rôles : STOCK_MANAGER, COLLECTION_AGENT, ADMIN.")
    @ApiResponse(responseCode = "200", description = "Alerte avec ses destinataires")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR : identifiant non numérique")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND : alerte inexistante")
    public AlertDetailResponse get(@PathVariable Long id) {
        return alertService.get(id);
    }

    @PreAuthorize("hasAnyRole('STOCK_MANAGER','ADMIN')")
    @PatchMapping("/{id}/status")
    @Operation(summary = "Clôturer une alerte",
            description = "Seule transition : OPEN → CLOSED ; renseigne closedAt et closedReason. Rôles : STOCK_MANAGER, ADMIN.")
    @ApiResponse(responseCode = "200", description = "Alerte clôturée")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR (status absent, reason > 500) ou MALFORMED_JSON")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND : alerte inexistante")
    @ApiResponse(responseCode = "409", description = "INVALID_STATUS_TRANSITION (déjà CLOSED ou cible autre que CLOSED) "
            + "ou CONCURRENT_UPDATE")
    public AlertResponse updateStatus(@PathVariable Long id, @Valid @RequestBody AlertStatusUpdateRequest request) {
        return alertService.updateStatus(id, request);
    }
}
