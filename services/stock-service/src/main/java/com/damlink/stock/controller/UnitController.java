package com.damlink.stock.controller;

import com.damlink.stock.config.OpenApiConfig;
import com.damlink.stock.domain.BloodGroup;
import com.damlink.stock.domain.ProductType;
import com.damlink.stock.domain.UnitStatus;
import com.damlink.stock.dto.MovementResponse;
import com.damlink.stock.dto.StockLevelResponse;
import com.damlink.stock.dto.UnitResponse;
import com.damlink.stock.dto.UnitStatusUpdateRequest;
import com.damlink.stock.service.UnitService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PagedModel;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Unités de stock (contrat §4) : HTTP seulement, règles dans UnitService. */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER)
@RequestMapping("/api/v1/units")
@Tag(name = "Unités", description = "Inventaire, niveaux de stock, quarantaine et journal des mouvements")
public class UnitController {

    private final UnitService unitService;

    public UnitController(UnitService unitService) {
        this.unitService = unitService;
    }

    @Operation(summary = "Rechercher les unités (page, tri par défaut expiryDate,asc)")
    @PreAuthorize("hasRole('STOCK_MANAGER')")
    @GetMapping
    public PagedModel<UnitResponse> search(@RequestParam(required = false) BloodGroup bloodGroup,
                                           @RequestParam(required = false) UnitStatus status,
                                           @RequestParam(required = false) ProductType productType,
                                           @RequestParam(required = false) Long centerId,
                                           @PageableDefault(size = 20)
                                           @SortDefault.SortDefaults({
                                                   @SortDefault(sort = "expiryDate", direction = Sort.Direction.ASC),
                                                   @SortDefault(sort = "id", direction = Sort.Direction.ASC)})
                                           Pageable pageable) {
        return new PagedModel<>(unitService.search(bloodGroup, status, productType, centerId, pageable));
    }

    @Operation(summary = "Niveaux de stock par groupe (8 lignes par centre ; sans centerId : centres actifs)")
    @PreAuthorize("hasRole('STOCK_MANAGER')")
    @GetMapping("/summary")
    public List<StockLevelResponse> summary(@RequestParam(required = false) Long centerId) {
        return unitService.summary(centerId);
    }

    @Operation(summary = "Lire une unité (HOSPITAL : seulement une unité qui lui a été délivrée)")
    @PreAuthorize("hasAnyRole('STOCK_MANAGER', 'HOSPITAL')")
    @GetMapping("/{code}")
    public UnitResponse getByCode(@PathVariable String code) {
        return unitService.getByCode(code);
    }

    @Operation(summary = "Journal des mouvements d'une unité (ordre chronologique)")
    @PreAuthorize("hasRole('STOCK_MANAGER')")
    @GetMapping("/{code}/movements")
    public List<MovementResponse> movements(@PathVariable String code) {
        return unitService.movements(code);
    }

    @Operation(summary = "Quarantaine, levée de quarantaine (AVAILABLE) ou destruction ; motif obligatoire")
    @PreAuthorize("hasRole('STOCK_MANAGER')")
    @PatchMapping("/{code}/status")
    public UnitResponse changeStatus(@PathVariable String code, @Valid @RequestBody UnitStatusUpdateRequest request) {
        return unitService.changeStatus(code, request);
    }
}
