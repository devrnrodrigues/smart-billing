package com.devrenanrodrigues.smartbillingai.ai.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class StructuredAiExecutionTracker implements AiExecutionTracker {

    public static final String EXECUTIONS_METRIC = "ai.executions.total";
    public static final String LATENCY_METRIC = "ai.executions.latency";
    public static final String TOKENS_METRIC = "ai.tokens.total";

    private static final Logger LOGGER = LoggerFactory.getLogger(StructuredAiExecutionTracker.class);

    private final MeterRegistry meterRegistry;

    public StructuredAiExecutionTracker(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Override
    public void track(AiExecutionRecord record) {
        String agentTag = record.agentType().name();
        String modelTag = record.model();
        String statusTag = record.status().name();

        Counter.builder(EXECUTIONS_METRIC)
                .tag("agent", agentTag)
                .tag("model", modelTag)
                .tag("status", statusTag)
                .register(meterRegistry)
                .increment();

        Timer.builder(LATENCY_METRIC)
                .tag("agent", agentTag)
                .tag("model", modelTag)
                .tag("status", statusTag)
                .register(meterRegistry)
                .record(Duration.ofMillis(record.latencyMs()));

        recordTokenMetric(agentTag, modelTag, "prompt", record.promptTokens());
        recordTokenMetric(agentTag, modelTag, "output", record.outputTokens());
        recordTokenMetric(agentTag, modelTag, "total", record.totalTokens());

        logExecution(record);
    }

    private void recordTokenMetric(String agentTag, String modelTag, String tokenType, int tokenCount) {
        if (tokenCount <= 0) {
            return;
        }
        Counter.builder(TOKENS_METRIC)
                .tag("agent", agentTag)
                .tag("model", modelTag)
                .tag("type", tokenType)
                .register(meterRegistry)
                .increment(tokenCount);
    }

    private void logExecution(AiExecutionRecord record) {
        if (record.status() == AiExecutionStatus.SUCCESS) {
            LOGGER.info(
                    "ai_execution executionId={} agent={} referenceId={} model={} status={} latencyMs={} promptTokens={} outputTokens={} totalTokens={} executedAt={}",
                    record.executionId(),
                    record.agentType(),
                    record.referenceId(),
                    record.model(),
                    record.status(),
                    record.latencyMs(),
                    record.promptTokens(),
                    record.outputTokens(),
                    record.totalTokens(),
                    record.executedAt()
            );
            return;
        }

        LOGGER.warn(
                "ai_execution executionId={} agent={} referenceId={} model={} status={} latencyMs={} promptTokens={} outputTokens={} totalTokens={} errorReason={} executedAt={}",
                record.executionId(),
                record.agentType(),
                record.referenceId(),
                record.model(),
                record.status(),
                record.latencyMs(),
                record.promptTokens(),
                record.outputTokens(),
                record.totalTokens(),
                record.errorReason(),
                record.executedAt()
        );
    }
}
