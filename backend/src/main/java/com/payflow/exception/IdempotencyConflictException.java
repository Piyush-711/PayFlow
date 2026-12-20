package com.payflow.exception;

public class IdempotencyConflictException extends RuntimeException {
    private final int httpStatus;

    public IdempotencyConflictException(String message, int httpStatus) {
        super(message);
        this.httpStatus = httpStatus;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
