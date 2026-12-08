package com.devrenanrodrigues.smartbillingai.ai.orchestrator;

import java.util.UUID;

public record AiAgentExecutionResult<T>(
        UUID executionId,
        AiAgentType agentType,
        UUID referenceId,
        T result,
        String model,
        long latencyMs,
        int promptTokens,
        int outputTokens,
        int totalTokens
) {
}
