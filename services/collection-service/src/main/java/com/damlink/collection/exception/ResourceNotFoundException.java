package com.damlink.collection.exception;

import lombok.Getter;

@Getter
public class ResourceNotFoundException extends RuntimeException {

    // Code stable par défaut, conservé pour les usages existants
    public static final String DEFAULT_CODE = "RESOURCE_NOT_FOUND";

    private final String code;

    public ResourceNotFoundException(String message) {
        this(DEFAULT_CODE, message);
    }

    public ResourceNotFoundException(String code, String message) {
        super(message);
        this.code = code;
    }
}
