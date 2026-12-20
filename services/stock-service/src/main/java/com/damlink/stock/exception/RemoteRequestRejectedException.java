package com.damlink.stock.exception;

/**
 * transfusion-service a refusé la requête (400 ou autre 4xx) : c'est une réponse, pas une panne.
 * Le statut et le code Problem Details de l'appelé sont relayés, jamais transformés en 503.
 */
public class RemoteRequestRejectedException extends RuntimeException {

    private final int status;
    private final String code;

    public RemoteRequestRejectedException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
