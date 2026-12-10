package com.damlink.geo.exception;

/**
 * Paramètre de requête invalide détecté dans le service, parce que sa borne dépend de la
 * configuration (radiusKm > damlink.geo.max-radius-km) : 400 VALIDATION_ERROR (contrat §5).
 */
public class InvalidRequestParameterException extends RuntimeException {

    private final String field;

    public InvalidRequestParameterException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
