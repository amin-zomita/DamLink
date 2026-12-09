package com.damlink.template.dto;

import java.util.List;

/** Réponse de GET /api/v1/template/ping : ce que le service lit du jeton et du Config Server. */
public record PingResponse(String sub, String username, List<String> roles, Long hospitalId, String message) {
}
