package com.devrenanrodrigues.smartbillingai.ai.observability;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentType;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.lang.reflect.RecordComponent;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class StructuredAiExecutionTrackerTest {

    private SimpleMeterRegistry meterRegistry;
    private StructuredAiExecutionTracker tracker;
    private Logger trackerLogger;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        tracker = new StructuredAiExecutionTracker(meterRegistry);
        trackerLogger = (Logger) LoggerFactory.getLogger(StructuredAiExecutionTracker.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        trackerLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        trackerLogger.detachAppender(logAppender);
        meterRegistry.close();
    }

    @Test
    void shouldRecordExecutionCounterLatencyTimerAndTokenCountersWithExpectedTags() {
        AiExecutionRecord record = new AiExecutionRecord(
                UUID.randomUUID(),
                AiAgentType.RECOVERY_AGENT,
                UUID.randomUUID(),
                "gemini-2.5-flash",
                AiExecutionStatus.SUCCESS,
                450L,
                140,
                65,
                205,
                null,
                OffsetDateTime.now()
        );

        tracker.track(record);

        Counter executionCounter = meterRegistry.find(StructuredAiExecutionTracker.EXECUTIONS_METRIC)
                .tag("agent", "RECOVERY_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("status", "SUCCESS")
                .counter();
        assertThat(executionCounter).isNotNull();
        assertThat(executionCounter.count()).isEqualTo(1.0);

        Timer latencyTimer = meterRegistry.find(StructuredAiExecutionTracker.LATENCY_METRIC)
                .tag("agent", "RECOVERY_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("status", "SUCCESS")
                .timer();
        assertThat(latencyTimer).isNotNull();
        assertThat(latencyTimer.count()).isEqualTo(1L);
        assertThat(latencyTimer.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(450.0);

        Counter promptTokensCounter = meterRegistry.find(StructuredAiExecutionTracker.TOKENS_METRIC)
                .tag("agent", "RECOVERY_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("type", "prompt")
                .counter();
        Counter outputTokensCounter = meterRegistry.find(StructuredAiExecutionTracker.TOKENS_METRIC)
                .tag("agent", "RECOVERY_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("type", "output")
                .counter();
        Counter totalTokensCounter = meterRegistry.find(StructuredAiExecutionTracker.TOKENS_METRIC)
                .tag("agent", "RECOVERY_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("type", "total")
                .counter();

        assertThat(promptTokensCounter).isNotNull();
        assertThat(promptTokensCounter.count()).isEqualTo(140.0);
        assertThat(outputTokensCounter).isNotNull();
        assertThat(outputTokensCounter.count()).isEqualTo(65.0);
        assertThat(totalTokensCounter).isNotNull();
        assertThat(totalTokensCounter.count()).isEqualTo(205.0);
    }

    @Test
    void shouldIncrementCountersAcrossMultipleExecutionsAndSkipZeroTokenCounters() {
        tracker.track(new AiExecutionRecord(
                UUID.randomUUID(),
                AiAgentType.RECOVERY_AGENT,
                UUID.randomUUID(),
                "gemini-2.5-flash",
                AiExecutionStatus.SUCCESS,
                200L,
                100,
                50,
                150,
                null,
                OffsetDateTime.now()
        ));
        tracker.track(new AiExecutionRecord(
                UUID.randomUUID(),
                AiAgentType.RECOVERY_AGENT,
                UUID.randomUUID(),
                "gemini-2.5-flash",
                AiExecutionStatus.SUCCESS,
                300L,
                80,
                40,
                120,
                null,
                OffsetDateTime.now()
        ));
        tracker.track(new AiExecutionRecord(
                UUID.randomUUID(),
                AiAgentType.RECOVERY_AGENT,
                UUID.randomUUID(),
                "gemini-2.5-flash",
                AiExecutionStatus.TIMEOUT,
                5000L,
                0,
                0,
                0,
                "GEMINI_TIMEOUT",
                OffsetDateTime.now()
        ));

        Counter successCounter = meterRegistry.find(StructuredAiExecutionTracker.EXECUTIONS_METRIC)
                .tag("agent", "RECOVERY_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("status", "SUCCESS")
                .counter();
        Counter timeoutCounter = meterRegistry.find(StructuredAiExecutionTracker.EXECUTIONS_METRIC)
                .tag("agent", "RECOVERY_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("status", "TIMEOUT")
                .counter();
        Counter totalTokensCounter = meterRegistry.find(StructuredAiExecutionTracker.TOKENS_METRIC)
                .tag("agent", "RECOVERY_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("type", "total")
                .counter();

        assertThat(successCounter).isNotNull();
        assertThat(successCounter.count()).isEqualTo(2.0);
        assertThat(timeoutCounter).isNotNull();
        assertThat(timeoutCounter.count()).isEqualTo(1.0);
        assertThat(totalTokensCounter).isNotNull();
        assertThat(totalTokensCounter.count()).isEqualTo(270.0);
    }

    @Test
    void shouldEmitStructuredLogsWithoutSensitiveFields() {
        UUID executionId = UUID.randomUUID();
        UUID referenceId = UUID.randomUUID();
        tracker.track(new AiExecutionRecord(
                executionId,
                AiAgentType.RECOVERY_AGENT,
                referenceId,
                "gemini-2.5-flash",
                AiExecutionStatus.SUCCESS,
                320L,
                120,
                60,
                180,
                null,
                OffsetDateTime.now()
        ));
        tracker.track(new AiExecutionRecord(
                UUID.randomUUID(),
                AiAgentType.RECOVERY_AGENT,
                referenceId,
                "gemini-2.5-flash",
                AiExecutionStatus.PROVIDER_ERROR,
                95L,
                0,
                0,
                0,
                "GEMINI_PROVIDER_ERROR",
                OffsetDateTime.now()
        ));

        assertThat(logAppender.list).hasSize(2);
        ILoggingEvent successEvent = logAppender.list.get(0);
        ILoggingEvent failureEvent = logAppender.list.get(1);

        assertThat(successEvent.getLevel()).isEqualTo(Level.INFO);
        assertThat(successEvent.getFormattedMessage())
                .contains("ai_execution")
                .contains("executionId=" + executionId)
                .contains("agent=RECOVERY_AGENT")
                .contains("referenceId=" + referenceId)
                .contains("model=gemini-2.5-flash")
                .contains("status=SUCCESS")
                .contains("latencyMs=320")
                .contains("promptTokens=120")
                .contains("outputTokens=60")
                .contains("totalTokens=180")
                .doesNotContain("apiKey", "documentNumber", "email", "generatedMessage", "prompt=");

        assertThat(failureEvent.getLevel()).isEqualTo(Level.WARN);
        assertThat(failureEvent.getFormattedMessage())
                .contains("status=PROVIDER_ERROR")
                .contains("errorReason=GEMINI_PROVIDER_ERROR");

        List<String> recordFields = Arrays.stream(AiExecutionRecord.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
        assertThat(recordFields)
                .doesNotContain("apiKey", "documentNumber", "email", "prompt", "generatedMessage", "recommendation");
    }

    @Test
    void shouldRecordMetricsAndSafeStructuredLogsForPaymentIntelligenceAgent() {
        UUID executionId = UUID.randomUUID();
        UUID referenceId = UUID.randomUUID();
        AiExecutionRecord record = new AiExecutionRecord(
                executionId,
                AiAgentType.PAYMENT_INTELLIGENCE_AGENT,
                referenceId,
                "gemini-2.5-flash",
                AiExecutionStatus.SUCCESS,
                610L,
                250,
                110,
                360,
                null,
                OffsetDateTime.now()
        );

        tracker.track(record);

        Counter executionCounter = meterRegistry.find(StructuredAiExecutionTracker.EXECUTIONS_METRIC)
                .tag("agent", "PAYMENT_INTELLIGENCE_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("status", "SUCCESS")
                .counter();
        Timer latencyTimer = meterRegistry.find(StructuredAiExecutionTracker.LATENCY_METRIC)
                .tag("agent", "PAYMENT_INTELLIGENCE_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("status", "SUCCESS")
                .timer();
        Counter promptCounter = meterRegistry.find(StructuredAiExecutionTracker.TOKENS_METRIC)
                .tag("agent", "PAYMENT_INTELLIGENCE_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("type", "prompt")
                .counter();
        Counter outputCounter = meterRegistry.find(StructuredAiExecutionTracker.TOKENS_METRIC)
                .tag("agent", "PAYMENT_INTELLIGENCE_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("type", "output")
                .counter();
        Counter totalCounter = meterRegistry.find(StructuredAiExecutionTracker.TOKENS_METRIC)
                .tag("agent", "PAYMENT_INTELLIGENCE_AGENT")
                .tag("model", "gemini-2.5-flash")
                .tag("type", "total")
                .counter();

        assertThat(executionCounter).isNotNull();
        assertThat(executionCounter.count()).isEqualTo(1.0);
        assertThat(latencyTimer).isNotNull();
        assertThat(latencyTimer.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(610.0);
        assertThat(promptCounter).isNotNull();
        assertThat(promptCounter.count()).isEqualTo(250.0);
        assertThat(outputCounter).isNotNull();
        assertThat(outputCounter.count()).isEqualTo(110.0);
        assertThat(totalCounter).isNotNull();
        assertThat(totalCounter.count()).isEqualTo(360.0);

        assertThat(logAppender.list).hasSize(1);
        assertThat(logAppender.list.get(0).getFormattedMessage())
                .contains("agent=PAYMENT_INTELLIGENCE_AGENT")
                .contains("executionId=" + executionId)
                .contains("referenceId=" + referenceId)
                .contains("status=SUCCESS")
                .contains("totalTokens=360")
                .doesNotContain("apiKey", "documentNumber", "email", "executiveSummary", "prompt=");
    }
}
