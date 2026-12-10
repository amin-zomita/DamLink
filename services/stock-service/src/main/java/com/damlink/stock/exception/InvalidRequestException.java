package com.damlink.stock.exception;

/**
 * Entrée invalide détectée par le service (motif obligatoire selon la transition, centre inconnu
 * ou inactif) : 400 VALIDATION_ERROR avec errors = [{field, message}], comme Bean Validation.
 */
public class InvalidRequestException extends RuntimeException {

    private final String field;

    public InvalidRequestException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
