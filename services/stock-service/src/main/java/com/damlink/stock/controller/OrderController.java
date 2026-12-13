package com.damlink.stock.controller;

import com.damlink.stock.config.OpenApiConfig;
import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.OrderStatus;
import com.damlink.stock.domain.Urgency;
import com.damlink.stock.dto.CreateOrderRequest;
import com.damlink.stock.dto.OrderResponse;
import com.damlink.stock.dto.OrderStatusUpdateRequest;
import com.damlink.stock.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PagedModel;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/** Commandes des hôpitaux (contrat §4) : HTTP seulement, règles et propriété dans OrderService. */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RequestMapping("/api/v1/orders")
@Tag(name = "Commandes", description = "Commandes des hôpitaux, réservation FEFO, délivrance")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @Operation(summary = "Créer une commande (hospitalId pris du jeton)")
    @PreAuthorize("hasRole('HOSPITAL')")
    @PostMapping
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
        OrderResponse created = orderService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/orders/" + created.id())).body(created);
    }

    @Operation(summary = "Rechercher les commandes (HOSPITAL : les siennes ; tri par défaut createdAt,desc)")
    @PreAuthorize("hasAnyRole('HOSPITAL', 'STOCK_MANAGER')")
    @GetMapping
    public PagedModel<OrderResponse> search(@RequestParam(required = false) OrderStatus status,
                                            @RequestParam(required = false) Long hospitalId,
                                            @RequestParam(required = false) BloodGroup bloodGroup,
                                            @RequestParam(required = false) Urgency urgency,
                                            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
                                            Pageable pageable) {
        return new PagedModel<>(orderService.search(status, hospitalId, bloodGroup, urgency, pageable));
    }

    @Operation(summary = "Lire une commande (HOSPITAL : propriétaire seulement)")
    @PreAuthorize("hasAnyRole('HOSPITAL', 'STOCK_MANAGER')")
    @GetMapping("/{id}")
    public OrderResponse get(@PathVariable Long id) {
        return orderService.get(id);
    }

    @Operation(summary = "Changer le statut (STOCK_MANAGER ; HOSPITAL propriétaire : CANCELLED seulement)")
    @PreAuthorize("hasAnyRole('HOSPITAL', 'STOCK_MANAGER')")
    @PatchMapping("/{id}/status")
    public OrderResponse changeStatus(@PathVariable Long id, @Valid @RequestBody OrderStatusUpdateRequest request) {
        return orderService.changeStatus(id, request);
    }
}
