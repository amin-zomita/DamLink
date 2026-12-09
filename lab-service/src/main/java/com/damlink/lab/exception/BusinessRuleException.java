package com.damlink.lab.exception;

/** Règle métier violée : renvoyée en 409 avec un code stable que le front peut traduire. */
public class BusinessRuleException extends RuntimeException {

    private final String code;

    public BusinessRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
