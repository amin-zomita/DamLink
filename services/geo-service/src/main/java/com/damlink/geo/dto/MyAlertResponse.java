package com.damlink.geo.dto;

import com.damlink.geo.domain.BloodGroup;

import java.time.Instant;

/** Vue du donneur : ni les autres destinataires, ni les chiffres de stock (contrat §3). */
public record MyAlertResponse(Long alertId, String centerName, double centerLatitude, double centerLongitude,
                              BloodGroup bloodGroup, double distanceKm, Instant createdAt) {
}
