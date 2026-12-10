package com.damlink.geo.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Paramètres métier lus depuis config-repo/geo-service.properties (préfixe damlink.geo.*, contrat §9).
 * Les valeurs par défaut s'appliquent si le Config Server n'est pas joint (import optional:).
 *
 * @param defaultRadiusKm rayon des alertes et de /donors/nearby sans radiusKm
 * @param maxRadiusKm     borne haute de radiusKm (au-delà : 400 VALIDATION_ERROR)
 * @param maxRecipients   nombre maximal de donneurs retenus par recherche et par alerte
 */
@ConfigurationProperties(prefix = "damlink.geo")
public record GeoProperties(@DefaultValue("10") double defaultRadiusKm,
                            @DefaultValue("100") double maxRadiusKm,
                            @DefaultValue("50") int maxRecipients) {
}
