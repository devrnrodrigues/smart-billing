package com.devrenanrodrigues.smartbillingai.ai.observability;

import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentType;
import java.time.OffsetDateTime;
import java.util.UUID;

public record AiExecutionRecord(
        UUID executionId,
        AiAgentType agentType,
        UUID referenceId,
        String model,
        AiExecutionStatus status,
        long latencyMs,
        int promptTokens,
        int outputTokens,
        int totalTokens,
        String errorReason,
        OffsetDateTime executedAt
) {

    public AiExecutionRecord {
        if (model == null || model.isBlank()) {
            model = "unknown";
        }
        if (latencyMs < 0L) {
            latencyMs = 0L;
        }
        if (promptTokens < 0) {
            promptTokens = 0;
        }
        if (outputTokens < 0) {
            outputTokens = 0;
        }
        if (totalTokens < 0) {
            totalTokens = 0;
        }
    }
}
