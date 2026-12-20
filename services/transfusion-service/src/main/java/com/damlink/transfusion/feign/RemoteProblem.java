package com.damlink.transfusion.feign;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;

/**
 * Code stable et détail du Problem Details renvoyé par le service appelé (réponse 4xx), pour les relayer.
 * Corps absent, illisible ou sans code : valeurs par défaut.
 */
record RemoteProblem(String code, String detail) {

    static final String DEFAULT_CODE = "REMOTE_REQUEST_REJECTED";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    static RemoteProblem of(FeignException ex, String defaultCode, String defaultDetail) {
        JsonNode body = null;
        try {
            body = MAPPER.readTree(ex.contentUTF8());
        } catch (JsonProcessingException ignored) {
            // corps non JSON : valeurs par défaut
        }
        return new RemoteProblem(text(body, "code", defaultCode), text(body, "detail", defaultDetail));
    }

    private static String text(JsonNode body, String field, String defaultValue) {
        String value = body == null ? null : body.path(field).asText(null);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
