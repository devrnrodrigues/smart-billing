package com.devrenanrodrigues.smartbillingai.support.security;

public class UnauthorizedSupportAccessException extends RuntimeException {

    public UnauthorizedSupportAccessException(String message) {
        super(message);
    }

    public UnauthorizedSupportAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
