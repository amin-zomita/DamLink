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

    private ErrorCodes() {
    }
}
