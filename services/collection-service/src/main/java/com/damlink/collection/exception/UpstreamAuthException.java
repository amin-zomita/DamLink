package com.damlink.collection.exception;

import lombok.Getter;

@Getter
public class UpstreamAuthException extends RuntimeException {
    private final int status;

    public UpstreamAuthException(int status, String message) {
        super(message);
        this.status = status;
    }
}