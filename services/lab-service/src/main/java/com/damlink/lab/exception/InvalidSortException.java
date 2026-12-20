package com.damlink.lab.exception;

/** Tri demandé sur une propriété hors liste blanche : 400 VALIDATION_ERROR sur le paramètre sort. */
public class InvalidSortException extends RuntimeException {

    public InvalidSortException(String property) {
        super("tri impossible sur la propriété « " + property + " »");
    }
}
