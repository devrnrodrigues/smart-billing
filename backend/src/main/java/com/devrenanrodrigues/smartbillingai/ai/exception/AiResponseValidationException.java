package com.devrenanrodrigues.smartbillingai.ai.exception;

public class AiResponseValidationException extends RuntimeException {

    private final String model;
    private final int promptTokens;
    private final int outputTokens;
    private final int totalTokens;

    public AiResponseValidationException(String message) {
        this(message, null, null, 0, 0, 0);
    }

    public AiResponseValidationException(String message, Throwable cause) {
        this(message, cause, null, 0, 0, 0);
    }

    public AiResponseValidationException(
            String message,
            Throwable cause,
            String model,
            int promptTokens,
            int outputTokens,
            int totalTokens
    ) {
        super(message, cause);
        this.model = model;
        this.promptTokens = Math.max(0, promptTokens);
        this.outputTokens = Math.max(0, outputTokens);
        this.totalTokens = Math.max(0, totalTokens);
    }

    public String getModel() {
        return model;
    }

    public int getPromptTokens() {
        return promptTokens;
    }

    public int getOutputTokens() {
        return outputTokens;
    }

    public int getTotalTokens() {
        return totalTokens;
    }
}
