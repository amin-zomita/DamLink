package com.damlink.stock.client.dto;

/** Copie locale de l'hôpital renvoyé par transfusion-service (contrat stock-service §8) : champs utiles seulement. */
public record HospitalDto(Long id, String name, boolean active) {
}
