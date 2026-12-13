package com.damlink.template.messaging.event;

/** Payload de l'événement d'exemple template.sample.created (produit par le modèle). */
public record SampleCreatedPayload(Long id, String name) {
}
