package com.damlink.geo.controller;

import com.damlink.geo.domain.AlertStatus;
import com.damlink.geo.dto.AlertDetailResponse;
import com.damlink.geo.dto.AlertResponse;
import com.damlink.geo.dto.AlertStatusUpdateRequest;
import com.damlink.geo.dto.MyAlertResponse;
import com.damlink.geo.security.CurrentUser;
import com.damlink.geo.service.AlertService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Alertes d'urgence (contrat §4). G-1 : toute route exige un jeton valide ; les @PreAuthorize par
 * rôle arrivent en G-2. Pas de @Validated sur la classe : les contraintes des @RequestParam sont
 * vérifiées par la validation intégrée de Spring MVC (HandlerMethodValidationException → 400
 * VALIDATION_ERROR, contrat §5).
 */
@RestController
@RequestMapping("/api/v1/geo/alerts")
public class AlertController {

    private final AlertService alertService;
    private final CurrentUser currentUser;

    public AlertController(AlertService alertService, CurrentUser currentUser) {
        this.alertService = alertService;
        this.currentUser = currentUser;
    }

    /** Tri createdAt décroissant (puis id), 20 par page par défaut, 100 au plus. */
    @GetMapping
    public Page<AlertResponse> list(@RequestParam(required = false) AlertStatus status,
                                    @RequestParam(defaultValue = "0") @Min(0) int page,
                                    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        return alertService.list(status, pageable);
    }

    /** Déclaré avant /{id} ; {id} est typé Long, « me » n'y est donc jamais confondu. */
    @GetMapping("/me")
    public List<MyAlertResponse> myAlerts() {
        return alertService.myAlerts(currentUser.username());
    }

    @GetMapping("/{id}")
    public AlertDetailResponse get(@PathVariable Long id) {
        return alertService.get(id);
    }

    @PatchMapping("/{id}/status")
    public AlertResponse updateStatus(@PathVariable Long id, @Valid @RequestBody AlertStatusUpdateRequest request) {
        return alertService.updateStatus(id, request);
    }
}
