package com.damlink.transfusion.exception;

/**
 * Codes d'erreur stables partagés par plusieurs règles (guide §9).
 * Le front s'appuie sur ces valeurs : ne pas les renommer sans changer le contrat.
 */
public final class ErrorCodes {

    /** Refus de propriété : ressource d'un autre hôpital (403). Le refus de rôle est géré par Spring Security. */
    public static final String FORBIDDEN = "FORBIDDEN";

    /** Jeton HOSPITAL sans claim hospital_id exploitable (403), même code que stock-service. */
    public static final String HOSPITAL_CLAIM_MISSING = "HOSPITAL_CLAIM_MISSING";

    private ErrorCodes() {
    }
}
