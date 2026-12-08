package com.devrenanrodrigues.smartbillingai.common.exception;

public record FieldValidationError(
        String field,
        String message
) {
}
