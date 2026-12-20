package com.damlink.geo.dto;

import com.damlink.geo.domain.AlertStatus;
import com.damlink.geo.domain.BloodGroup;

import java.time.Instant;
import java.util.List;

/** AlertResponse + destinataires triés par distance croissante (contrat §3). */
public record AlertDetailResponse(Long id, Long centerId, String centerName, double centerLatitude, double centerLongitude,
                                  BloodGroup bloodGroup, List<BloodGroup> compatibleGroups, double radiusKm,
                                  int availableUnits, int threshold, AlertStatus status, int recipientCount,
                                  Instant createdAt, Instant closedAt, List<RecipientResponse> recipients) {
}
