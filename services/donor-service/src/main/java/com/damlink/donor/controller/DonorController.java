package com.damlink.donor.controller;

import com.damlink.donor.domain.BloodGroup;
import com.damlink.donor.dto.CreateDeferralRequest;
import com.damlink.donor.dto.CreateDonorRequest;
import com.damlink.donor.dto.DeferralResponse;
import com.damlink.donor.dto.DonorResponse;
import com.damlink.donor.dto.EligibilityResponse;
import com.damlink.donor.security.CurrentUser;
import com.damlink.donor.service.DonorService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/donors")
public class DonorController {

    private final DonorService donorService;
    private final CurrentUser currentUser;

    public DonorController(DonorService donorService, CurrentUser currentUser) {
        this.donorService = donorService;
        this.currentUser = currentUser;
    }

    @PreAuthorize("hasRole('DONOR')")
    @PostMapping
    public ResponseEntity<DonorResponse> create(@Valid @RequestBody CreateDonorRequest request) {
        DonorResponse created = donorService.create(currentUser.id(), currentUser.username(), request);
        return ResponseEntity.created(URI.create("/api/v1/donors/" + created.id())).body(created);
    }

    @PreAuthorize("hasRole('DONOR')")
    @GetMapping("/me")
    public DonorResponse me() {
        return donorService.getMe();
    }

    @PreAuthorize("hasRole('DONOR')")
    @PutMapping("/me")
    public DonorResponse updateMe(@Valid @RequestBody CreateDonorRequest request) {
        return donorService.updateMe(request);
    }

    // Éligibilité du donneur connecté (appelé par MS2 avec le jeton relayé)
    @PreAuthorize("hasRole('DONOR')")
    @GetMapping("/me/eligibility")
    public EligibilityResponse myEligibility() {
        return donorService.myEligibility();
    }

    @PreAuthorize("hasAnyRole('COLLECTION_AGENT','ADMIN')")
    @GetMapping
    public Page<DonorResponse> search(@RequestParam(required = false) BloodGroup bloodGroup,
                                      @RequestParam(required = false) String city,
                                      Pageable pageable) {
        return donorService.search(bloodGroup, city, DonorSort.checked(pageable));
    }

    @PreAuthorize("hasAnyRole('DONOR','COLLECTION_AGENT','ADMIN')")
    @GetMapping("/{id}/eligibility")
    public EligibilityResponse eligibility(@PathVariable Long id) {
        return donorService.eligibility(id);
    }

    @PreAuthorize("hasRole('COLLECTION_AGENT')")
    @PostMapping("/{id}/deferrals")
    public ResponseEntity<DeferralResponse> addDeferral(@PathVariable Long id,
                                                        @Valid @RequestBody CreateDeferralRequest request) {
        DeferralResponse created = donorService.addDeferral(id, request);
        return ResponseEntity.status(201).body(created);
    }

    @PreAuthorize("hasAnyRole('DONOR','COLLECTION_AGENT','ADMIN')")
    @PutMapping("/{id}")
    public DonorResponse update(@PathVariable Long id, @Valid @RequestBody CreateDonorRequest request) {
        return donorService.update(id, request);
    }

    // Désactivation : le profil et l'historique sont conservés (contrat §2.3)
    @PreAuthorize("hasAnyRole('DONOR','COLLECTION_AGENT','ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        donorService.deactivate(id);
        return ResponseEntity.noContent().build();
    }
}