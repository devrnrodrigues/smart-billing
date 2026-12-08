package com.devrenanrodrigues.smartbillingai.ai.orchestrator;

import com.devrenanrodrigues.smartbillingai.ai.config.GeminiProperties;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.ai.observability.AiExecutionRecord;
import com.devrenanrodrigues.smartbillingai.ai.observability.AiExecutionStatus;
import com.devrenanrodrigues.smartbillingai.ai.observability.AiExecutionTracker;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContext;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.intelligence.agent.PaymentIntelligenceAgent;
import com.devrenanrodrigues.smartbillingai.intelligence.agent.PaymentIntelligenceAiOutput;
import com.devrenanrodrigues.smartbillingai.reconciliation.agent.ReconciliationAgent;
import com.devrenanrodrigues.smartbillingai.reconciliation.agent.ReconciliationAiOutput;
import com.devrenanrodrigues.smartbillingai.recovery.agent.RecoveryAgent;
import com.devrenanrodrigues.smartbillingai.recovery.agent.RecoveryAiOutput;
import com.devrenanrodrigues.smartbillingai.support.agent.CustomerSupportAgent;
import com.devrenanrodrigues.smartbillingai.support.agent.CustomerSupportAiOutput;
import com.devrenanrodrigues.smartbillingai.support.agent.CustomerSupportPromptBuilder;
import com.devrenanrodrigues.smartbillingai.support.security.AuthenticatedCustomerPrincipal;
import com.devrenanrodrigues.smartbillingai.support.security.UnauthorizedSupportAccessException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class AiOrchestrator {

    private static final String REQUIRED_AGENT_TYPE_MESSAGE = "O tipo de agente de IA é obrigatório.";
    private static final String REQUIRED_REFERENCE_ID_MESSAGE = "O identificador de referência é obrigatório.";
    private static final String REQUIRED_ANALYTICS_CONTEXT_MESSAGE = "O contexto analítico de pagamentos é obrigatório.";
    private static final String PAYMENT_INTELLIGENCE_CONTEXT_REQUIRED_MESSAGE = "A execução do agente de inteligência de pagamentos requer o contexto analítico.";
    private static final String CUSTOMER_SUPPORT_PARAMETERS_REQUIRED_MESSAGE =
            "A execução do agente de suporte ao cliente requer a identidade autenticada e a pergunta do cliente.";
    private static final String RECONCILIATION_CONTEXT_REQUIRED_MESSAGE =
            "A execução do agente de conciliação requer o contexto de conciliação.";
    private static final String REQUIRED_RECONCILIATION_CONTEXT_MESSAGE =
            "O contexto de conciliação financeira é obrigatório.";
    private static final String UNAUTHORIZED_PRINCIPAL_MESSAGE = "Identidade autenticada do cliente é obrigatória.";
    private static final String REQUIRED_CUSTOMER_QUESTION_MESSAGE = "A pergunta do cliente é obrigatória.";
    private static final String CUSTOMER_QUESTION_TOO_LONG_MESSAGE =
            "A pergunta do cliente excede o limite de caracteres permitido.";

    private final RecoveryAgent recoveryAgent;
    private final PaymentIntelligenceAgent paymentIntelligenceAgent;
    private final CustomerSupportAgent customerSupportAgent;
    private final ReconciliationAgent reconciliationAgent;
    private final AiExecutionTracker aiExecutionTracker;
    private final GeminiProperties geminiProperties;
    private final Clock clock;

    @Autowired
    public AiOrchestrator(
            RecoveryAgent recoveryAgent,
            PaymentIntelligenceAgent paymentIntelligenceAgent,
            CustomerSupportAgent customerSupportAgent,
            ReconciliationAgent reconciliationAgent,
            AiExecutionTracker aiExecutionTracker,
            GeminiProperties geminiProperties
    ) {
        this(
                recoveryAgent,
                paymentIntelligenceAgent,
                customerSupportAgent,
                reconciliationAgent,
                aiExecutionTracker,
                geminiProperties,
                Clock.systemDefaultZone()
        );
    }

    AiOrchestrator(
            RecoveryAgent recoveryAgent,
            PaymentIntelligenceAgent paymentIntelligenceAgent,
            CustomerSupportAgent customerSupportAgent,
            ReconciliationAgent reconciliationAgent,
            AiExecutionTracker aiExecutionTracker,
            GeminiProperties geminiProperties,
            Clock clock
    ) {
        this.recoveryAgent = recoveryAgent;
        this.paymentIntelligenceAgent = paymentIntelligenceAgent;
        this.customerSupportAgent = customerSupportAgent;
        this.reconciliationAgent = reconciliationAgent;
        this.aiExecutionTracker = aiExecutionTracker;
        this.geminiProperties = geminiProperties;
        this.clock = clock;
    }

    public AiAgentExecutionResult<?> execute(AiAgentType agentType, UUID referenceId) {
        validateArguments(agentType, referenceId);

        return switch (agentType) {
            case RECOVERY_AGENT -> executeRecoveryAnalysis(referenceId);
            case PAYMENT_INTELLIGENCE_AGENT -> throw new IllegalArgumentException(
                    PAYMENT_INTELLIGENCE_CONTEXT_REQUIRED_MESSAGE
            );
            case CUSTOMER_SUPPORT_AGENT -> throw new IllegalArgumentException(
                    CUSTOMER_SUPPORT_PARAMETERS_REQUIRED_MESSAGE
            );
            case RECONCILIATION_AGENT -> throw new IllegalArgumentException(
                    RECONCILIATION_CONTEXT_REQUIRED_MESSAGE
            );
        };
    }

    public AiAgentExecutionResult<RecoveryAiOutput> executeRecoveryAnalysis(UUID invoiceId) {
        validateArguments(AiAgentType.RECOVERY_AGENT, invoiceId);
        return executeTracked(AiAgentType.RECOVERY_AGENT, invoiceId, () -> recoveryAgent.execute(invoiceId));
    }

    public AiAgentExecutionResult<PaymentIntelligenceAiOutput> executePaymentIntelligenceAnalysis(
            UUID analysisReferenceId,
            PaymentAnalyticsContext context
    ) {
        validateArguments(AiAgentType.PAYMENT_INTELLIGENCE_AGENT, analysisReferenceId);
        if (context == null) {
            throw new IllegalArgumentException(REQUIRED_ANALYTICS_CONTEXT_MESSAGE);
        }
        return executeTracked(
                AiAgentType.PAYMENT_INTELLIGENCE_AGENT,
                analysisReferenceId,
                () -> paymentIntelligenceAgent.execute(context)
        );
    }

    public AiAgentExecutionResult<CustomerSupportAiOutput> executeCustomerSupport(
            AuthenticatedCustomerPrincipal principal,
            String customerQuestion
    ) {
        if (principal == null || principal.customerId() == null) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_PRINCIPAL_MESSAGE);
        }
        if (customerQuestion == null || customerQuestion.isBlank()) {
            throw new IllegalArgumentException(REQUIRED_CUSTOMER_QUESTION_MESSAGE);
        }
        if (customerQuestion.trim().length() > CustomerSupportPromptBuilder.MAX_QUESTION_LENGTH) {
            throw new IllegalArgumentException(CUSTOMER_QUESTION_TOO_LONG_MESSAGE);
        }
        return executeTracked(
                AiAgentType.CUSTOMER_SUPPORT_AGENT,
                principal.customerId(),
                () -> customerSupportAgent.execute(principal, customerQuestion)
        );
    }

    public AiAgentExecutionResult<ReconciliationAiOutput> executeReconciliationAnalysis(
            UUID reconciliationReferenceId,
            ReconciliationContext context
    ) {
        validateArguments(AiAgentType.RECONCILIATION_AGENT, reconciliationReferenceId);
        if (context == null) {
            throw new IllegalArgumentException(REQUIRED_RECONCILIATION_CONTEXT_MESSAGE);
        }
        return executeTracked(
                AiAgentType.RECONCILIATION_AGENT,
                reconciliationReferenceId,
                () -> reconciliationAgent.execute(context)
        );
    }

    private <T> AiAgentExecutionResult<T> executeTracked(
            AiAgentType agentType,
            UUID referenceId,
            Supplier<AiAgentOutput<T>> invocation
    ) {
        UUID executionId = UUID.randomUUID();
        long startNanos = System.nanoTime();
        String fallbackModel = geminiProperties.model();

        try {
            AiAgentOutput<T> agentOutput = invocation.get();
            long latencyMs = elapsedMillis(startNanos);

            AiExecutionRecord successRecord = new AiExecutionRecord(
                    executionId,
                    agentType,
                    referenceId,
                    agentOutput.model(),
                    AiExecutionStatus.SUCCESS,
                    latencyMs,
                    agentOutput.promptTokens(),
                    agentOutput.outputTokens(),
                    agentOutput.totalTokens(),
                    null,
                    OffsetDateTime.now(clock)
            );
            aiExecutionTracker.track(successRecord);

            return new AiAgentExecutionResult<>(
                    executionId,
                    agentType,
                    referenceId,
                    agentOutput.output(),
                    agentOutput.model(),
                    latencyMs,
                    agentOutput.promptTokens(),
                    agentOutput.outputTokens(),
                    agentOutput.totalTokens()
            );
        } catch (AiExecutionException exception) {
            AiExecutionStatus status = mapErrorType(exception.getErrorType());
            trackFailure(
                    executionId,
                    agentType,
                    referenceId,
                    fallbackModel,
                    status,
                    elapsedMillis(startNanos),
                    0,
                    0,
                    0,
                    mapErrorReason(status)
            );
            throw exception;
        } catch (AiResponseValidationException exception) {
            String resolvedModel = exception.getModel() != null && !exception.getModel().isBlank()
                    ? exception.getModel()
                    : fallbackModel;
            trackFailure(
                    executionId,
                    agentType,
                    referenceId,
                    resolvedModel,
                    AiExecutionStatus.VALIDATION_ERROR,
                    elapsedMillis(startNanos),
                    exception.getPromptTokens(),
                    exception.getOutputTokens(),
                    exception.getTotalTokens(),
                    "AI_RESPONSE_VALIDATION_FAILED"
            );
            throw exception;
        } catch (ResourceNotFoundException exception) {
            trackFailure(
                    executionId,
                    agentType,
                    referenceId,
                    fallbackModel,
                    AiExecutionStatus.VALIDATION_ERROR,
                    elapsedMillis(startNanos),
                    0,
                    0,
                    0,
                    "REFERENCE_NOT_FOUND"
            );
            throw exception;
        } catch (UnauthorizedSupportAccessException exception) {
            trackFailure(
                    executionId,
                    agentType,
                    referenceId,
                    fallbackModel,
                    AiExecutionStatus.VALIDATION_ERROR,
                    elapsedMillis(startNanos),
                    0,
                    0,
                    0,
                    "UNAUTHORIZED_SUPPORT_ACCESS"
            );
            throw exception;
        } catch (RuntimeException exception) {
            trackFailure(
                    executionId,
                    agentType,
                    referenceId,
                    fallbackModel,
                    AiExecutionStatus.PROVIDER_ERROR,
                    elapsedMillis(startNanos),
                    0,
                    0,
                    0,
                    "UNEXPECTED_AGENT_ERROR"
            );
            throw exception;
        }
    }

    private void trackFailure(
            UUID executionId,
            AiAgentType agentType,
            UUID referenceId,
            String model,
            AiExecutionStatus status,
            long latencyMs,
            int promptTokens,
            int outputTokens,
            int totalTokens,
            String errorReason
    ) {
        AiExecutionRecord failureRecord = new AiExecutionRecord(
                executionId,
                agentType,
                referenceId,
                model,
                status,
                latencyMs,
                promptTokens,
                outputTokens,
                totalTokens,
                errorReason,
                OffsetDateTime.now(clock)
        );
        aiExecutionTracker.track(failureRecord);
    }

    private void validateArguments(AiAgentType agentType, UUID referenceId) {
        if (agentType == null) {
            throw new IllegalArgumentException(REQUIRED_AGENT_TYPE_MESSAGE);
        }
        if (referenceId == null) {
            throw new IllegalArgumentException(REQUIRED_REFERENCE_ID_MESSAGE);
        }
    }

    private AiExecutionStatus mapErrorType(AiErrorType errorType) {
        if (errorType == null) {
            return AiExecutionStatus.PROVIDER_ERROR;
        }
        return switch (errorType) {
            case TIMEOUT -> AiExecutionStatus.TIMEOUT;
            case CONFIGURATION_ERROR -> AiExecutionStatus.CONFIGURATION_ERROR;
            case VALIDATION_ERROR -> AiExecutionStatus.VALIDATION_ERROR;
            case PROVIDER_ERROR -> AiExecutionStatus.PROVIDER_ERROR;
        };
    }

    private String mapErrorReason(AiExecutionStatus status) {
        return switch (status) {
            case TIMEOUT -> "GEMINI_TIMEOUT";
            case CONFIGURATION_ERROR -> "GEMINI_CONFIGURATION_ERROR";
            case VALIDATION_ERROR -> "AI_RESPONSE_VALIDATION_FAILED";
            case PROVIDER_ERROR -> "GEMINI_PROVIDER_ERROR";
            case SUCCESS -> null;
        };
    }

    private long elapsedMillis(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }
}
