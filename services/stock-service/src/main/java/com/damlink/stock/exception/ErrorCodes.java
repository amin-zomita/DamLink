package com.damlink.stock.exception;

/** Codes d'erreur stables du contrat (§5), lus par le front. */
public final class ErrorCodes {

    public static final String INSUFFICIENT_STOCK = "INSUFFICIENT_STOCK";
    public static final String UNIT_NOT_DELIVERABLE = "UNIT_NOT_DELIVERABLE";
    public static final String UNIT_ALREADY_RESERVED = "UNIT_ALREADY_RESERVED";
    public static final String CONCURRENT_UPDATE = "CONCURRENT_UPDATE";
    public static final String INVALID_STATUS_TRANSITION = "INVALID_STATUS_TRANSITION";
    public static final String UNIT_EXPIRED = "UNIT_EXPIRED";
    public static final String CENTER_INACTIVE = "CENTER_INACTIVE";
    /** Interne au consommateur de transfusion.recorded (jamais renvoyé en HTTP) : hôpital différent de deliveredToHospitalId. */
    public static final String HOSPITAL_MISMATCH = "HOSPITAL_MISMATCH";
    /** 409 : l'hôpital du claim hospital_id est inconnu de transfusion-service (404 de MS5). */
    public static final String HOSPITAL_NOT_FOUND = "HOSPITAL_NOT_FOUND";
    /** 409 : l'hôpital existe dans transfusion-service mais il est inactif. */
    public static final String HOSPITAL_INACTIVE = "HOSPITAL_INACTIVE";

    private ErrorCodes() {
    }
}
