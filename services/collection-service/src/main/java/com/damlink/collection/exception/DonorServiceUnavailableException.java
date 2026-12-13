package com.damlink.collection.exception;

/**
 * donor-service (MS1) injoignable : panne, délai dépassé, erreur 5xx ou circuit ouvert.
 * Interceptée par AppointmentService pour créer un rendez-vous PENDING_VERIFICATION.
 */
public class DonorServiceUnavailableException extends RuntimeException {

    public DonorServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
