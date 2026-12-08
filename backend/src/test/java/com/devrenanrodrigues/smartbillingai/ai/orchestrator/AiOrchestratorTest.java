package com.devrenanrodrigues.smartbillingai.ai.orchestrator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.ai.config.GeminiProperties;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.ai.observability.AiExecutionRecord;
import com.devrenanrodrigues.smartbillingai.ai.observability.AiExecutionStatus;
import com.devrenanrodrigues.smartbillingai.ai.observability.AiExecutionTracker;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentFailurePatterns;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentPeriodComparison;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendDirection;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendGranularity;
import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.SampleConfidenceLevel;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.intelligence.agent.PaymentIntelligenceAgent;
import com.devrenanrodrigues.smartbillingai.intelligence.agent.PaymentIntelligenceAiOutput;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentHealthStatus;
import com.devrenanrodrigues.smartbillingai.reconciliation.agent.ReconciliationAgent;
import com.devrenanrodrigues.smartbillingai.reconciliation.agent.ReconciliationAiOutput;
import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationStatus;
import com.devrenanrodrigues.smartbillingai.recovery.agent.RecoveryAgent;
import com.devrenanrodrigues.smartbillingai.recovery.agent.RecoveryAiOutput;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RiskLevel;
import com.devrenanrodrigues.smartbillingai.support.agent.CustomerSupportAgent;
import com.devrenanrodrigues.smartbillingai.support.agent.CustomerSupportAiOutput;
import com.devrenanrodrigues.smartbillingai.support.agent.SupportTopic;
import com.devrenanrodrigues.smartbillingai.support.security.AuthenticatedCustomerPrincipal;
import com.devrenanrodrigues.smartbillingai.support.security.UnauthorizedSupportAccessException;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.repository.Repository;

@ExtendWith(MockitoExtension.class)
class AiOrchestratorTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-15T14:30:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock
    private RecoveryAgent recoveryAgent;

    @Mock
    private PaymentIntelligenceAgent paymentIntelligenceAgent;

    @Mock
    private CustomerSupportAgent customerSupportAgent;

    @Mock
    private ReconciliationAgent reconciliationAgent;

    @Mock
    private AiExecutionTracker aiExecutionTracker;

    private AiOrchestrator aiOrchestrator;

    @BeforeEach
    void setUp() {
        GeminiProperties properties = new GeminiProperties(
                "secret-test-key",
                "https://generativelanguage.googleapis.com",
                "gemini-2.5-flash",
                Duration.ofSeconds(5),
                Duration.ofSeconds(20),
                0.2,
                1024
        );
        aiOrchestrator = new AiOrchestrator(
                recoveryAgent,
                paymentIntelligenceAgent,
                customerSupportAgent,
                reconciliationAgent,
                aiExecutionTracker,
                properties,
                FIXED_CLOCK
        );
    }

    @Test
    void shouldExecuteRecoveryAgentSuccessfullyAndTrackExecutionMetadata() {
        UUID invoiceId = UUID.randomUUID();
        RecoveryAiOutput recoveryOutput = new RecoveryAiOutput(
                RiskLevel.HIGH,
                "Contato prioritário via financeiro.",
                "Olá, sua fatura está pendente."
        );
        AiAgentOutput<RecoveryAiOutput> agentOutput = new AiAgentOutput<>(
                recoveryOutput,
                "gemini-2.5-flash",
                150,
                80,
                230
        );

        when(recoveryAgent.execute(invoiceId)).thenReturn(agentOutput);

        AiAgentExecutionResult<RecoveryAiOutput> executionResult = aiOrchestrator.executeRecoveryAnalysis(invoiceId);

        assertThat(executionResult.executionId()).isNotNull();
        assertThat(executionResult.agentType()).isEqualTo(AiAgentType.RECOVERY_AGENT);
        assertThat(executionResult.referenceId()).isEqualTo(invoiceId);
        assertThat(executionResult.result()).isEqualTo(recoveryOutput);
        assertThat(executionResult.model()).isEqualTo("gemini-2.5-flash");
        assertThat(executionResult.latencyMs()).isGreaterThanOrEqualTo(0L);
        assertThat(executionResult.promptTokens()).isEqualTo(150);
        assertThat(executionResult.outputTokens()).isEqualTo(80);
        assertThat(executionResult.totalTokens()).isEqualTo(230);

        ArgumentCaptor<AiExecutionRecord> recordCaptor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(recordCaptor.capture());

        AiExecutionRecord tracked = recordCaptor.getValue();
        assertThat(tracked.executionId()).isEqualTo(executionResult.executionId());
        assertThat(tracked.agentType()).isEqualTo(AiAgentType.RECOVERY_AGENT);
        assertThat(tracked.referenceId()).isEqualTo(invoiceId);
        assertThat(tracked.model()).isEqualTo("gemini-2.5-flash");
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.SUCCESS);
        assertThat(tracked.latencyMs()).isEqualTo(executionResult.latencyMs());
        assertThat(tracked.promptTokens()).isEqualTo(150);
        assertThat(tracked.outputTokens()).isEqualTo(80);
        assertThat(tracked.totalTokens()).isEqualTo(230);
        assertThat(tracked.errorReason()).isNull();
        assertThat(tracked.executedAt()).isEqualTo(OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC));
    }

    @Test
    void shouldDispatchRecoveryAgentThroughCentralExecuteMethod() {
        UUID invoiceId = UUID.randomUUID();
        RecoveryAiOutput recoveryOutput = new RecoveryAiOutput(
                RiskLevel.LOW,
                "Enviar lembrete cordial.",
                "Olá, lembramos da sua fatura."
        );
        when(recoveryAgent.execute(invoiceId))
                .thenReturn(new AiAgentOutput<>(recoveryOutput, "gemini-2.5-flash", 90, 45, 135));

        AiAgentExecutionResult<?> result = aiOrchestrator.execute(AiAgentType.RECOVERY_AGENT, invoiceId);

        assertThat(result.agentType()).isEqualTo(AiAgentType.RECOVERY_AGENT);
        assertThat(result.referenceId()).isEqualTo(invoiceId);
        assertThat(result.result()).isEqualTo(recoveryOutput);
    }

    @Test
    void shouldTrackTimeoutFailureAndPropagateOriginalException() {
        UUID invoiceId = UUID.randomUUID();
        AiExecutionException timeoutException = new AiExecutionException(
                AiErrorType.TIMEOUT,
                "Tempo limite excedido ao consultar o serviço de inteligência artificial."
        );

        when(recoveryAgent.execute(invoiceId)).thenThrow(timeoutException);

        assertThatThrownBy(() -> aiOrchestrator.executeRecoveryAnalysis(invoiceId))
                .isSameAs(timeoutException);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());

        AiExecutionRecord tracked = captor.getValue();
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.TIMEOUT);
        assertThat(tracked.errorReason()).isEqualTo("GEMINI_TIMEOUT");
        assertThat(tracked.model()).isEqualTo("gemini-2.5-flash");
        assertThat(tracked.totalTokens()).isZero();
    }

    @Test
    void shouldTrackProviderErrorAndPropagateOriginalException() {
        UUID invoiceId = UUID.randomUUID();
        AiExecutionException providerException = new AiExecutionException(
                AiErrorType.PROVIDER_ERROR,
                "O serviço de inteligência artificial retornou um erro inesperado."
        );

        when(recoveryAgent.execute(invoiceId)).thenThrow(providerException);

        assertThatThrownBy(() -> aiOrchestrator.executeRecoveryAnalysis(invoiceId))
                .isSameAs(providerException);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());

        AiExecutionRecord tracked = captor.getValue();
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.PROVIDER_ERROR);
        assertThat(tracked.errorReason()).isEqualTo("GEMINI_PROVIDER_ERROR");
    }

    @Test
    void shouldTrackConfigurationErrorAndPropagateOriginalException() {
        UUID invoiceId = UUID.randomUUID();
        AiExecutionException configException = new AiExecutionException(
                AiErrorType.CONFIGURATION_ERROR,
                "A chave da API Gemini não está configurada."
        );

        when(recoveryAgent.execute(invoiceId)).thenThrow(configException);

        assertThatThrownBy(() -> aiOrchestrator.executeRecoveryAnalysis(invoiceId))
                .isSameAs(configException);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());

        AiExecutionRecord tracked = captor.getValue();
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.CONFIGURATION_ERROR);
        assertThat(tracked.errorReason()).isEqualTo("GEMINI_CONFIGURATION_ERROR");
    }

    @Test
    void shouldTrackValidationErrorWithConsumedTokensAndPropagateOriginalException() {
        UUID invoiceId = UUID.randomUUID();
        AiResponseValidationException validationException = new AiResponseValidationException(
                "O nível de risco retornado pela inteligência artificial é inválido.",
                null,
                "gemini-2.5-flash",
                110,
                40,
                150
        );

        when(recoveryAgent.execute(invoiceId)).thenThrow(validationException);

        assertThatThrownBy(() -> aiOrchestrator.executeRecoveryAnalysis(invoiceId))
                .isSameAs(validationException);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());

        AiExecutionRecord tracked = captor.getValue();
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.VALIDATION_ERROR);
        assertThat(tracked.errorReason()).isEqualTo("AI_RESPONSE_VALIDATION_FAILED");
        assertThat(tracked.model()).isEqualTo("gemini-2.5-flash");
        assertThat(tracked.promptTokens()).isEqualTo(110);
        assertThat(tracked.outputTokens()).isEqualTo(40);
        assertThat(tracked.totalTokens()).isEqualTo(150);
    }

    @Test
    void shouldTrackResourceNotFoundAndPropagateOriginalException() {
        UUID invoiceId = UUID.randomUUID();
        ResourceNotFoundException notFoundException = new ResourceNotFoundException("Fatura não encontrada.");

        when(recoveryAgent.execute(invoiceId)).thenThrow(notFoundException);

        assertThatThrownBy(() -> aiOrchestrator.executeRecoveryAnalysis(invoiceId))
                .isSameAs(notFoundException);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());

        AiExecutionRecord tracked = captor.getValue();
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.VALIDATION_ERROR);
        assertThat(tracked.errorReason()).isEqualTo("REFERENCE_NOT_FOUND");
    }

    @Test
    void shouldRejectNullArgumentsWithoutInvokingAgentOrTracker() {
        UUID referenceId = UUID.randomUUID();

        assertThatThrownBy(() -> aiOrchestrator.execute(null, referenceId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O tipo de agente de IA é obrigatório.");

        assertThatThrownBy(() -> aiOrchestrator.execute(AiAgentType.RECOVERY_AGENT, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O identificador de referência é obrigatório.");

        verifyNoInteractions(recoveryAgent, aiExecutionTracker);
    }

    @Test
    void shouldExecutePaymentIntelligenceAgentSuccessfullyAndTrackMetadata() {
        UUID analysisReferenceId = UUID.randomUUID();
        PaymentAnalyticsContext context = buildAnalyticsContext();
        PaymentIntelligenceAiOutput expectedOutput = new PaymentIntelligenceAiOutput(
                PaymentHealthStatus.ATTENTION,
                "Taxa de aprovação em 75,00% exige atenção em cartão.",
                List.of("PIX apresentou 100% de aprovação."),
                List.of("Recusas concentradas em cartão."),
                List.of("Estimular migração para PIX.")
        );

        when(paymentIntelligenceAgent.execute(context))
                .thenReturn(new AiAgentOutput<>(expectedOutput, "gemini-2.5-flash", 220, 95, 315));

        AiAgentExecutionResult<PaymentIntelligenceAiOutput> result =
                aiOrchestrator.executePaymentIntelligenceAnalysis(analysisReferenceId, context);

        assertThat(result.executionId()).isNotNull();
        assertThat(result.agentType()).isEqualTo(AiAgentType.PAYMENT_INTELLIGENCE_AGENT);
        assertThat(result.referenceId()).isEqualTo(analysisReferenceId);
        assertThat(result.result()).isEqualTo(expectedOutput);
        assertThat(result.model()).isEqualTo("gemini-2.5-flash");
        assertThat(result.latencyMs()).isGreaterThanOrEqualTo(0L);
        assertThat(result.promptTokens()).isEqualTo(220);
        assertThat(result.outputTokens()).isEqualTo(95);
        assertThat(result.totalTokens()).isEqualTo(315);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());

        AiExecutionRecord tracked = captor.getValue();
        assertThat(tracked.executionId()).isEqualTo(result.executionId());
        assertThat(tracked.agentType()).isEqualTo(AiAgentType.PAYMENT_INTELLIGENCE_AGENT);
        assertThat(tracked.referenceId()).isEqualTo(analysisReferenceId);
        assertThat(tracked.model()).isEqualTo("gemini-2.5-flash");
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.SUCCESS);
        assertThat(tracked.promptTokens()).isEqualTo(220);
        assertThat(tracked.outputTokens()).isEqualTo(95);
        assertThat(tracked.totalTokens()).isEqualTo(315);
        assertThat(tracked.errorReason()).isNull();
    }

    @Test
    void shouldTrackPaymentIntelligenceAiExecutionExceptionAndPropagateOriginalException() {
        UUID analysisReferenceId = UUID.randomUUID();
        PaymentAnalyticsContext context = buildAnalyticsContext();
        AiExecutionException providerException = new AiExecutionException(
                AiErrorType.PROVIDER_ERROR,
                "O serviço de inteligência artificial retornou um erro inesperado."
        );

        when(paymentIntelligenceAgent.execute(context)).thenThrow(providerException);

        assertThatThrownBy(() -> aiOrchestrator.executePaymentIntelligenceAnalysis(analysisReferenceId, context))
                .isSameAs(providerException);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());

        AiExecutionRecord tracked = captor.getValue();
        assertThat(tracked.agentType()).isEqualTo(AiAgentType.PAYMENT_INTELLIGENCE_AGENT);
        assertThat(tracked.referenceId()).isEqualTo(analysisReferenceId);
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.PROVIDER_ERROR);
        assertThat(tracked.errorReason()).isEqualTo("GEMINI_PROVIDER_ERROR");
        assertThat(tracked.totalTokens()).isZero();
    }

    @Test
    void shouldTrackPaymentIntelligenceValidationExceptionWithConsumedTokens() {
        UUID analysisReferenceId = UUID.randomUUID();
        PaymentAnalyticsContext context = buildAnalyticsContext();
        AiResponseValidationException validationException = new AiResponseValidationException(
                "A resposta da inteligência artificial não está em formato JSON válido.",
                null,
                "gemini-2.5-flash",
                190,
                45,
                235
        );

        when(paymentIntelligenceAgent.execute(context)).thenThrow(validationException);

        assertThatThrownBy(() -> aiOrchestrator.executePaymentIntelligenceAnalysis(analysisReferenceId, context))
                .isSameAs(validationException);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());

        AiExecutionRecord tracked = captor.getValue();
        assertThat(tracked.agentType()).isEqualTo(AiAgentType.PAYMENT_INTELLIGENCE_AGENT);
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.VALIDATION_ERROR);
        assertThat(tracked.errorReason()).isEqualTo("AI_RESPONSE_VALIDATION_FAILED");
        assertThat(tracked.promptTokens()).isEqualTo(190);
        assertThat(tracked.outputTokens()).isEqualTo(45);
        assertThat(tracked.totalTokens()).isEqualTo(235);
    }

    @Test
    void shouldRejectNullParametersForPaymentIntelligenceAnalysis() {
        UUID analysisReferenceId = UUID.randomUUID();
        PaymentAnalyticsContext context = buildAnalyticsContext();

        assertThatThrownBy(() -> aiOrchestrator.executePaymentIntelligenceAnalysis(null, context))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O identificador de referência é obrigatório.");

        assertThatThrownBy(() -> aiOrchestrator.executePaymentIntelligenceAnalysis(analysisReferenceId, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O contexto analítico de pagamentos é obrigatório.");

        assertThatThrownBy(() -> aiOrchestrator.execute(AiAgentType.PAYMENT_INTELLIGENCE_AGENT, analysisReferenceId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A execução do agente de inteligência de pagamentos requer o contexto analítico.");

        verifyNoInteractions(paymentIntelligenceAgent, recoveryAgent, customerSupportAgent, aiExecutionTracker);
    }

    @Test
    void shouldExecuteCustomerSupportAgentSuccessfullyAndTrackMetadata() {
        UUID customerId = UUID.randomUUID();
        AuthenticatedCustomerPrincipal principal = new AuthenticatedCustomerPrincipal(
                customerId,
                FIXED_INSTANT,
                FIXED_INSTANT.plusSeconds(900)
        );
        String question = "Quais são meus débitos em aberto?";
        CustomerSupportAiOutput expectedOutput = new CustomerSupportAiOutput(
                SupportTopic.OPEN_DEBTS,
                "Seu saldo total em aberto é de R$ 350,00 referente à fatura INV-ABCD23456789.",
                List.of("INV-ABCD23456789")
        );

        when(customerSupportAgent.execute(principal, question))
                .thenReturn(new AiAgentOutput<>(expectedOutput, "gemini-2.5-flash", 210, 70, 280));

        AiAgentExecutionResult<CustomerSupportAiOutput> result =
                aiOrchestrator.executeCustomerSupport(principal, question);

        assertThat(result.executionId()).isNotNull();
        assertThat(result.agentType()).isEqualTo(AiAgentType.CUSTOMER_SUPPORT_AGENT);
        assertThat(result.referenceId()).isEqualTo(customerId);
        assertThat(result.result()).isEqualTo(expectedOutput);
        assertThat(result.model()).isEqualTo("gemini-2.5-flash");
        assertThat(result.promptTokens()).isEqualTo(210);
        assertThat(result.outputTokens()).isEqualTo(70);
        assertThat(result.totalTokens()).isEqualTo(280);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());

        AiExecutionRecord tracked = captor.getValue();
        assertThat(tracked.agentType()).isEqualTo(AiAgentType.CUSTOMER_SUPPORT_AGENT);
        assertThat(tracked.referenceId()).isEqualTo(customerId);
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.SUCCESS);
        assertThat(tracked.totalTokens()).isEqualTo(280);
        assertThat(tracked.errorReason()).isNull();
    }

    @Test
    void shouldTrackCustomerSupportValidationExceptionWithConsumedTokens() {
        UUID customerId = UUID.randomUUID();
        AuthenticatedCustomerPrincipal principal = new AuthenticatedCustomerPrincipal(
                customerId,
                FIXED_INSTANT,
                FIXED_INSTANT.plusSeconds(900)
        );
        String question = "Qual minha fatura vencida?";
        AiResponseValidationException validationException = new AiResponseValidationException(
                "A resposta da inteligência artificial referencia um código de fatura inexistente no contexto do cliente.",
                null,
                "gemini-2.5-flash",
                200,
                50,
                250
        );

        when(customerSupportAgent.execute(principal, question)).thenThrow(validationException);

        assertThatThrownBy(() -> aiOrchestrator.executeCustomerSupport(principal, question))
                .isSameAs(validationException);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());

        AiExecutionRecord tracked = captor.getValue();
        assertThat(tracked.agentType()).isEqualTo(AiAgentType.CUSTOMER_SUPPORT_AGENT);
        assertThat(tracked.referenceId()).isEqualTo(customerId);
        assertThat(tracked.status()).isEqualTo(AiExecutionStatus.VALIDATION_ERROR);
        assertThat(tracked.errorReason()).isEqualTo("AI_RESPONSE_VALIDATION_FAILED");
        assertThat(tracked.promptTokens()).isEqualTo(200);
        assertThat(tracked.outputTokens()).isEqualTo(50);
        assertThat(tracked.totalTokens()).isEqualTo(250);
    }

    @Test
    void shouldRejectInvalidParametersForCustomerSupportWithoutInvokingAgentOrTracker() {
        UUID customerId = UUID.randomUUID();
        AuthenticatedCustomerPrincipal principal = new AuthenticatedCustomerPrincipal(
                customerId,
                FIXED_INSTANT,
                FIXED_INSTANT.plusSeconds(900)
        );

        assertThatThrownBy(() -> aiOrchestrator.executeCustomerSupport(null, "Pergunta?"))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Identidade autenticada do cliente é obrigatória.");

        assertThatThrownBy(() -> aiOrchestrator.executeCustomerSupport(principal, "   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A pergunta do cliente é obrigatória.");

        assertThatThrownBy(() -> aiOrchestrator.execute(AiAgentType.CUSTOMER_SUPPORT_AGENT, customerId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A execução do agente de suporte ao cliente requer a identidade autenticada e a pergunta do cliente.");

        verifyNoInteractions(customerSupportAgent, paymentIntelligenceAgent, recoveryAgent, reconciliationAgent, aiExecutionTracker);
    }

    @Test
    void shouldExecuteReconciliationAgentSuccessfullyAndTrackMetadata() {
        UUID reconciliationId = UUID.randomUUID();
        ReconciliationContext context = new ReconciliationContext(
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC),
                10L,
                8L,
                2L,
                2L,
                1L,
                1L,
                0L,
                0L,
                new BigDecimal("1000.00"),
                new BigDecimal("950.00"),
                false,
                List.of()
        );
        ReconciliationAiOutput expectedOutput = new ReconciliationAiOutput(
                ReconciliationStatus.ATTENTION,
                "Foram identificadas 2 faturas com divergências financeiras.",
                List.of("1 fatura PAID sem pagamentos aprovados suficientes."),
                List.of("Revisar os pagamentos vinculados às faturas divergentes.")
        );

        when(reconciliationAgent.execute(context))
                .thenReturn(new AiAgentOutput<>(expectedOutput, "gemini-2.5-flash", 260, 90, 350));

        AiAgentExecutionResult<ReconciliationAiOutput> result =
                aiOrchestrator.executeReconciliationAnalysis(reconciliationId, context);

        assertThat(result.executionId()).isNotNull();
        assertThat(result.agentType()).isEqualTo(AiAgentType.RECONCILIATION_AGENT);
        assertThat(result.referenceId()).isEqualTo(reconciliationId);
        assertThat(result.result()).isEqualTo(expectedOutput);
        assertThat(result.totalTokens()).isEqualTo(350);

        ArgumentCaptor<AiExecutionRecord> captor = ArgumentCaptor.forClass(AiExecutionRecord.class);
        verify(aiExecutionTracker).track(captor.capture());
        assertThat(captor.getValue().agentType()).isEqualTo(AiAgentType.RECONCILIATION_AGENT);
        assertThat(captor.getValue().status()).isEqualTo(AiExecutionStatus.SUCCESS);
    }

    @Test
    void shouldRejectInvalidParametersForReconciliationWithoutInvokingAgentOrTracker() {
        UUID referenceId = UUID.randomUUID();

        assertThatThrownBy(() -> aiOrchestrator.executeReconciliationAnalysis(referenceId, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O contexto de conciliação financeira é obrigatório.");

        assertThatThrownBy(() -> aiOrchestrator.execute(AiAgentType.RECONCILIATION_AGENT, referenceId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A execução do agente de conciliação requer o contexto de conciliação.");

        verifyNoInteractions(reconciliationAgent, aiExecutionTracker);
    }

    @Test
    void shouldNotHaveDirectDependencyOnAnyRepository() {
        List<Class<?>> fieldTypes = Arrays.stream(AiOrchestrator.class.getDeclaredFields())
                .<Class<?>>map(Field::getType)
                .toList();

        assertThat(fieldTypes).noneMatch(Repository.class::isAssignableFrom);
        assertThat(fieldTypes)
                .extracting(Class::getSimpleName)
                .noneMatch(name -> name.endsWith("Repository"));
    }

    private PaymentAnalyticsContext buildAnalyticsContext() {
        OffsetDateTime start = OffsetDateTime.of(2026, 11, 8, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2026, 12, 8, 0, 0, 0, 0, ZoneOffset.UTC);
        return new PaymentAnalyticsContext(
                start,
                end,
                30L,
                null,
                SampleConfidenceLevel.SUFFICIENT,
                14L,
                12L,
                9L,
                3L,
                1L,
                1L,
                new BigDecimal("75.00"),
                new BigDecimal("25.00"),
                new BigDecimal("10.00"),
                new BigDecimal("7.14"),
                new BigDecimal("2000.00"),
                new BigDecimal("1350.00"),
                new BigDecimal("450.00"),
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                new BigDecimal("150.00"),
                PaymentTrendGranularity.DAILY,
                PaymentTrendDirection.STABLE,
                List.of(),
                List.of(),
                new PaymentFailurePatterns(1L, 1L, new BigDecimal("33.33"), "CREDIT_CARD", new BigDecimal("50.00")),
                new PaymentPeriodComparison(10L, new BigDecimal("76.00"), new BigDecimal("-1.00"), new BigDecimal("1300.00"), new BigDecimal("3.85"))
        );
    }
}
