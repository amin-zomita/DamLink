package com.damlink.template.exception;

/** Ressource qui n'appartient pas à l'utilisateur connecté : 403, code FORBIDDEN. */
public class ForbiddenOperationException extends RuntimeException {

    public ForbiddenOperationException(String message) {
        super(message);
    }
}
