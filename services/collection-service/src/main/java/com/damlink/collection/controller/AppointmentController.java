package com.damlink.collection.controller;

import com.damlink.collection.dto.AppointmentResponse;
import com.damlink.collection.dto.CreateAppointmentRequest;
import com.damlink.collection.dto.UpdateAppointmentStatusRequest;
import com.damlink.collection.service.AppointmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/appointments")
@RequiredArgsConstructor
public class AppointmentController {

    private final AppointmentService appointmentService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('DONOR')")
    public AppointmentResponse bookAppointment(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateAppointmentRequest request
    ) {
        return appointmentService.bookAppointment(jwt.getSubject(), request);
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('DONOR')")
    public List<AppointmentResponse> getMyAppointments(@AuthenticationPrincipal Jwt jwt) {
        return appointmentService.getMyAppointments(jwt.getSubject());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('DONOR', 'COLLECTION_AGENT', 'QUALITY_AGENT')")
    public AppointmentResponse getAppointmentById(
            @PathVariable("id") Long id,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        boolean isStaff = hasAnyRole(authentication, "ROLE_COLLECTION_AGENT", "ROLE_QUALITY_AGENT");
        return appointmentService.getAppointmentById(id, jwt.getSubject(), isStaff);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('DONOR', 'COLLECTION_AGENT')")
    public AppointmentResponse updateStatus(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateAppointmentStatusRequest request,
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication
    ) {
        boolean isCollectionAgent = hasAnyRole(authentication, "ROLE_COLLECTION_AGENT");
        return appointmentService.updateStatus(id, request, jwt.getSubject(), isCollectionAgent);
    }

    private boolean hasAnyRole(Authentication auth, String... roles) {
        if (auth == null) {
            return false;
        }
        for (String role : roles) {
            boolean matched = auth.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals(role));
            if (matched) {
                return true;
            }
        }
        return false;
    }
}