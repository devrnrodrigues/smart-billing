package com.devrenanrodrigues.smartbillingai.ai.client;

public record GeminiCompletionResult(
        String rawContent,
        String model,
        int promptTokens,
        int outputTokens,
        int totalTokens,
        long latencyMs
) {
}
