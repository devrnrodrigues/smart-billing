package com.devrenanrodrigues.smartbillingai.ai.exception;

public class AiExecutionException extends RuntimeException {

    private final AiErrorType errorType;

    public AiExecutionException(AiErrorType errorType, String message) {
        super(message);
        this.errorType = errorType;
    }

    public AiExecutionException(AiErrorType errorType, String message, Throwable cause) {
        super(message, cause);
        this.errorType = errorType;
    }

    public AiErrorType getErrorType() {
        return errorType;
    }
}
