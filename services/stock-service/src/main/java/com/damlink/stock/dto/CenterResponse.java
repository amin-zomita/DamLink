package com.damlink.stock.dto;

/** Centre de stockage (contrat §3). */
public record CenterResponse(Long id, String code, String name, String city, double latitude, double longitude,
                             boolean active) {
}
