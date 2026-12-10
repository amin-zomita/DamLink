package com.damlink.geo.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.EnableSpringDataWebSupport;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

/**
 * Page<AlertResponse> sérialisée au format stable de Spring Data ({content, page:{size, number,
 * totalElements, totalPages}}) au lieu du JSON instable de PageImpl (contrat §3, « Page d'alertes »).
 */
@Configuration
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
public class WebConfig {
}
