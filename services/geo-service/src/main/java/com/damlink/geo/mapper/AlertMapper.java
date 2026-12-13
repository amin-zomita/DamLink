package com.damlink.geo.mapper;

import com.damlink.geo.domain.AlertRecipient;
import com.damlink.geo.domain.EmergencyAlert;
import com.damlink.geo.dto.AlertDetailResponse;
import com.damlink.geo.dto.AlertResponse;
import com.damlink.geo.dto.MyAlertResponse;
import com.damlink.geo.dto.RecipientResponse;

import java.util.List;

/** Conversions entité → DTO des alertes (à appeler dans une transaction : recipients est paresseux). */
public final class AlertMapper {

    private AlertMapper() {
    }

    public static AlertResponse toResponse(EmergencyAlert a) {
        return new AlertResponse(a.getId(), a.getCenterId(), a.getCenterName(), a.getCenterLatitude(),
                a.getCenterLongitude(), a.getBloodGroup(), List.copyOf(a.getCompatibleGroups()), a.getRadiusKm(),
                a.getAvailableUnits(), a.getThreshold(), a.getStatus(), a.getRecipients().size(),
                a.getCreatedAt(), a.getClosedAt());
    }

    public static AlertDetailResponse toDetail(EmergencyAlert a) {
        List<RecipientResponse> recipients = a.getRecipients().stream().map(AlertMapper::toRecipient).toList();
        return new AlertDetailResponse(a.getId(), a.getCenterId(), a.getCenterName(), a.getCenterLatitude(),
                a.getCenterLongitude(), a.getBloodGroup(), List.copyOf(a.getCompatibleGroups()), a.getRadiusKm(),
                a.getAvailableUnits(), a.getThreshold(), a.getStatus(), recipients.size(),
                a.getCreatedAt(), a.getClosedAt(), recipients);
    }

    public static RecipientResponse toRecipient(AlertRecipient r) {
        return new RecipientResponse(r.getDonorId(), r.getKeycloakUsername(), r.getDistanceKm(), r.getNotifiedAt());
    }

    public static MyAlertResponse toMyAlert(AlertRecipient r) {
        EmergencyAlert a = r.getAlert();
        return new MyAlertResponse(a.getId(), a.getCenterName(), a.getCenterLatitude(), a.getCenterLongitude(),
                a.getBloodGroup(), r.getDistanceKm(), a.getCreatedAt());
    }
}
