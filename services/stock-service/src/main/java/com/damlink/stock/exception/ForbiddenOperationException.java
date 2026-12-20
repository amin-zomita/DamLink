package com.damlink.stock.exception;

/**
 * Accès refusé par une règle de propriété : 403. Code FORBIDDEN par défaut (ressource d'un autre
 * hôpital, cible interdite) ou HOSPITAL_CLAIM_MISSING (jeton HOSPITAL sans claim hospital_id).
 */
public class ForbiddenOperationException extends RuntimeException {

    public static final String FORBIDDEN = "FORBIDDEN";
    public static final String HOSPITAL_CLAIM_MISSING = "HOSPITAL_CLAIM_MISSING";

    private final String code;

    public ForbiddenOperationException(String message) {
        this(FORBIDDEN, message);
    }

    public ForbiddenOperationException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
