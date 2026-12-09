package com.damlink.template.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Paramètres métier du service, lus depuis config-repo/template-service.properties
 * (préfixe damlink.template.*). La valeur par défaut s'applique si le Config Server
 * n'est pas joint (import optional:).
 */
@ConfigurationProperties(prefix = "damlink.template")
public record TemplateProperties(@DefaultValue("Config Server non joint") String pingMessage) {
}
