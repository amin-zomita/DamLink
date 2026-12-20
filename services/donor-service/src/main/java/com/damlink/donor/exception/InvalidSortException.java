package com.damlink.donor.exception;

/** Tri non autorisé (propriété ou option ignorecase) : 400 VALIDATION_ERROR sur le paramètre sort. */
public class InvalidSortException extends RuntimeException {
    public InvalidSortException(String property) {
        super("Tri refuse sur la propriete " + property);
    }
}
