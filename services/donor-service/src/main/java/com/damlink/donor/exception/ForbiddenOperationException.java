package com.damlink.donor.exception;

public class ForbiddenOperationException extends ApiException {
    public ForbiddenOperationException(String code, String message) {
        super(code, message);
    }
}