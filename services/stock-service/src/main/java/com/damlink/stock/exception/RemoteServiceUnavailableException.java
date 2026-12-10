package com.damlink.stock.exception;

/** Service appelé par Feign injoignable, sans repli possible : 503, code REMOTE_UNAVAILABLE. */
public class RemoteServiceUnavailableException extends RuntimeException {

    public RemoteServiceUnavailableException(String message) {
        super(message);
    }
}
