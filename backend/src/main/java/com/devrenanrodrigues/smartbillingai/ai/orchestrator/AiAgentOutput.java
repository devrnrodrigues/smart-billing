package com.devrenanrodrigues.smartbillingai.ai.orchestrator;

public record AiAgentOutput<T>(
        T output,
        String model,
        int promptTokens,
        int outputTokens,
        int totalTokens
) {
}
