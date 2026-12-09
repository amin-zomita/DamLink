package com.damlink.template.exception;

/**
 * Le service appelé par Feign a répondu 401 ou 403 : le statut est relayé tel quel
 * (règle d'or 7 : 401/403 ne deviennent jamais 503).
 */
public class RemoteAccessDeniedException extends RuntimeException {

    private final int status;

    public RemoteAccessDeniedException(int status) {
        super("Accès refusé par le service appelé (HTTP " + status + ")");
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
