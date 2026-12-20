package com.damlink.stock.exception;

/** Ressource inexistante : 404, code NOT_FOUND. */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
