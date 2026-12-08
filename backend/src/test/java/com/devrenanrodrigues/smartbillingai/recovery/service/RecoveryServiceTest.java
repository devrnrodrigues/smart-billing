package com.devrenanrodrigues.smartbillingai.recovery.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentExecutionResult;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentType;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiOrchestrator;
import com.devrenanrodrigues.smartbillingai.ai.tool.BillingContextTool;
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerPaymentHistorySummary;
import com.devrenanrodrigues.smartbillingai.ai.tool.OverdueInvoiceContext;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.recovery.agent.RecoveryAiOutput;
import com.devrenanrodrigues.smartbillingai.recovery.dto.RecoveryRecommendationResponse;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RecoveryRecommendation;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RiskLevel;
import com.devrenanrodrigues.smartbillingai.recovery.repository.RecoveryRecommendationRepository;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class RecoveryServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-15T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock
    private BillingContextTool billingContextTool;

    @Mock
    private AiOrchestrator aiOrchestrator;

    @Mock
    private RecoveryPersistenceService recoveryPersistenceService;

    @Mock
    private RecoveryRecommendationRepository recoveryRecommendationRepository;

    @Mock
    private InvoiceRepository invoiceRepository;

    private RecoveryService recoveryService;

    @BeforeEach
    void setUp() {
        RecoveryEligibilityValidator eligibilityValidator = new RecoveryEligibilityValidator(FIXED_CLOCK);
        recoveryService = new RecoveryService(
                billingContextTool,
                eligibilityValidator,
                aiOrchestrator,
                recoveryPersistenceService,
                recoveryRecommendationRepository,
                invoiceRepository
        );
    }

    @Test
    void shouldAnalyzeOverdueInvoiceAndPersistRecommendation() {
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID recommendationId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(
                invoiceId,
                customerId,
                InvoiceStatus.OVERDUE,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(10),
                new BigDecimal("350.00")
        );
        RecoveryAiOutput aiOutput = new RecoveryAiOutput(
                RiskLevel.HIGH,
                "Contato telefônico imediato com o financeiro.",
                "Olá Maria Oliveira, sua fatura está vencida."
        );
        AiAgentExecutionResult<RecoveryAiOutput> executionResult = new AiAgentExecutionResult<>(
                UUID.randomUUID(),
                AiAgentType.RECOVERY_AGENT,
                invoiceId,
                aiOutput,
                "gemini-2.5-flash",
                300L,
                120,
                60,
                180
        );
        RecoveryRecommendationResponse expectedResponse = new RecoveryRecommendationResponse(
                recommendationId,
                invoiceId,
                customerId,
                "Maria Oliveira",
                RiskLevel.HIGH,
                aiOutput.recommendation(),
                aiOutput.generatedMessage(),
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC)
        );

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);
        when(aiOrchestrator.executeRecoveryAnalysis(invoiceId)).thenReturn(executionResult);
        when(recoveryPersistenceService.saveValidatedRecommendation(invoiceId, aiOutput))
                .thenReturn(expectedResponse);

        RecoveryRecommendationResponse response = recoveryService.analyzeInvoice(invoiceId);

        assertThat(response).isEqualTo(expectedResponse);
        verify(aiOrchestrator).executeRecoveryAnalysis(invoiceId);
        verify(recoveryPersistenceService).saveValidatedRecommendation(invoiceId, aiOutput);
    }

    @Test
    void shouldAnalyzePendingInvoiceWithPastDueDateSuccessfully() {
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(
                invoiceId,
                customerId,
                InvoiceStatus.PENDING,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusHours(2),
                new BigDecimal("200.00")
        );
        RecoveryAiOutput aiOutput = new RecoveryAiOutput(
                RiskLevel.LOW,
                "Enviar lembrete cordial por canal oficial.",
                "Olá Maria Oliveira, identificamos uma fatura vencida."
        );
        AiAgentExecutionResult<RecoveryAiOutput> executionResult = new AiAgentExecutionResult<>(
                UUID.randomUUID(),
                AiAgentType.RECOVERY_AGENT,
                invoiceId,
                aiOutput,
                "gemini-2.5-flash",
                250L,
                100,
                50,
                150
        );
        RecoveryRecommendationResponse expectedResponse = new RecoveryRecommendationResponse(
                UUID.randomUUID(),
                invoiceId,
                customerId,
                "Maria Oliveira",
                RiskLevel.LOW,
                aiOutput.recommendation(),
                aiOutput.generatedMessage(),
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC)
        );

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);
        when(aiOrchestrator.executeRecoveryAnalysis(invoiceId)).thenReturn(executionResult);
        when(recoveryPersistenceService.saveValidatedRecommendation(invoiceId, aiOutput))
                .thenReturn(expectedResponse);

        RecoveryRecommendationResponse response = recoveryService.analyzeInvoice(invoiceId);

        assertThat(response.riskLevel()).isEqualTo(RiskLevel.LOW);
        verify(aiOrchestrator).executeRecoveryAnalysis(invoiceId);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenInvoiceDoesNotExist() {
        UUID invoiceId = UUID.randomUUID();

        when(billingContextTool.getOverdueInvoiceContext(invoiceId))
                .thenThrow(new ResourceNotFoundException("Fatura não encontrada."));

        assertThatThrownBy(() -> recoveryService.analyzeInvoice(invoiceId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");

        verifyNoInteractions(aiOrchestrator, recoveryPersistenceService);
    }

    @Test
    void shouldThrowConflictExceptionWhenInvoiceIsPaid() {
        UUID invoiceId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(
                invoiceId,
                UUID.randomUUID(),
                InvoiceStatus.PAID,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(5),
                BigDecimal.ZERO
        );

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);

        assertThatThrownBy(() -> recoveryService.analyzeInvoice(invoiceId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível gerar recomendação de recuperação para uma fatura já paga.");

        verifyNoInteractions(aiOrchestrator, recoveryPersistenceService);
    }

    @Test
    void shouldThrowConflictExceptionWhenInvoiceIsCancelled() {
        UUID invoiceId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(
                invoiceId,
                UUID.randomUUID(),
                InvoiceStatus.CANCELLED,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(5),
                new BigDecimal("300.00")
        );

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);

        assertThatThrownBy(() -> recoveryService.analyzeInvoice(invoiceId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível gerar recomendação de recuperação para uma fatura cancelada.");

        verifyNoInteractions(aiOrchestrator, recoveryPersistenceService);
    }

    @Test
    void shouldThrowConflictExceptionWhenPendingInvoiceIsNotYetOverdue() {
        UUID invoiceId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(
                invoiceId,
                UUID.randomUUID(),
                InvoiceStatus.PENDING,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).plusDays(3),
                new BigDecimal("300.00")
        );

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);

        assertThatThrownBy(() -> recoveryService.analyzeInvoice(invoiceId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("A fatura ainda não está vencida para análise de recuperação.");

        verifyNoInteractions(aiOrchestrator, recoveryPersistenceService);
    }

    @Test
    void shouldThrowConflictExceptionWhenRemainingBalanceIsZero() {
        UUID invoiceId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(
                invoiceId,
                UUID.randomUUID(),
                InvoiceStatus.OVERDUE,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(5),
                BigDecimal.ZERO
        );

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);

        assertThatThrownBy(() -> recoveryService.analyzeInvoice(invoiceId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("A fatura não possui saldo pendente para análise de recuperação.");

        verifyNoInteractions(aiOrchestrator, recoveryPersistenceService);
    }

    @Test
    void shouldPropagateOrchestratorFailureWithoutPersisting() {
        UUID invoiceId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(
                invoiceId,
                UUID.randomUUID(),
                InvoiceStatus.OVERDUE,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(5),
                new BigDecimal("400.00")
        );
        AiExecutionException providerError = new AiExecutionException(
                AiErrorType.PROVIDER_ERROR,
                "O serviço de inteligência artificial retornou um erro inesperado."
        );

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);
        when(aiOrchestrator.executeRecoveryAnalysis(invoiceId)).thenThrow(providerError);

        assertThatThrownBy(() -> recoveryService.analyzeInvoice(invoiceId))
                .isSameAs(providerError);

        verifyNoInteractions(recoveryPersistenceService);
    }

    @Test
    void shouldPropagatePersistenceFailureWhenInvoiceBecomesIneligibleDuringAiCall() {
        UUID invoiceId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(
                invoiceId,
                UUID.randomUUID(),
                InvoiceStatus.OVERDUE,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(5),
                new BigDecimal("400.00")
        );
        RecoveryAiOutput aiOutput = new RecoveryAiOutput(
                RiskLevel.MEDIUM,
                "Contato por e-mail.",
                "Olá, sua fatura está pendente."
        );
        AiAgentExecutionResult<RecoveryAiOutput> executionResult = new AiAgentExecutionResult<>(
                UUID.randomUUID(),
                AiAgentType.RECOVERY_AGENT,
                invoiceId,
                aiOutput,
                "gemini-2.5-flash",
                200L,
                100,
                50,
                150
        );

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);
        when(aiOrchestrator.executeRecoveryAnalysis(invoiceId)).thenReturn(executionResult);
        when(recoveryPersistenceService.saveValidatedRecommendation(invoiceId, aiOutput))
                .thenThrow(new ConflictException("Não é possível gerar recomendação de recuperação para uma fatura já paga."));

        assertThatThrownBy(() -> recoveryService.analyzeInvoice(invoiceId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível gerar recomendação de recuperação para uma fatura já paga.");
    }

    @Test
    void shouldReturnAllRecommendationsOrderedByCreatedAtDesc() {
        RecoveryRecommendation newer = buildRecommendation(
                UUID.randomUUID(),
                UUID.randomUUID(),
                RiskLevel.HIGH,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC)
        );
        RecoveryRecommendation older = buildRecommendation(
                UUID.randomUUID(),
                UUID.randomUUID(),
                RiskLevel.LOW,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusHours(3)
        );

        when(recoveryRecommendationRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")))
                .thenReturn(List.of(newer, older));

        List<RecoveryRecommendationResponse> responses = recoveryService.findAll();

        assertThat(responses).hasSize(2);
        assertThat(responses.get(0).id()).isEqualTo(newer.getId());
        assertThat(responses.get(1).id()).isEqualTo(older.getId());
    }

    @Test
    void shouldReturnRecommendationByIdWhenFound() {
        UUID recommendationId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        RecoveryRecommendation entity = buildRecommendation(
                recommendationId,
                invoiceId,
                RiskLevel.MEDIUM,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC)
        );

        when(recoveryRecommendationRepository.findById(recommendationId)).thenReturn(Optional.of(entity));

        RecoveryRecommendationResponse response = recoveryService.findById(recommendationId);

        assertThat(response.id()).isEqualTo(recommendationId);
        assertThat(response.invoiceId()).isEqualTo(invoiceId);
        assertThat(response.customerName()).isEqualTo("Maria Oliveira");
        assertThat(response.riskLevel()).isEqualTo(RiskLevel.MEDIUM);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenRecommendationNotFound() {
        UUID recommendationId = UUID.randomUUID();

        when(recoveryRecommendationRepository.findById(recommendationId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> recoveryService.findById(recommendationId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Recomendação de recuperação não encontrada.");
    }

    @Test
    void shouldReturnRecommendationsByInvoiceIdOrderedDescWhenInvoiceExists() {
        UUID invoiceId = UUID.randomUUID();
        RecoveryRecommendation entity = buildRecommendation(
                UUID.randomUUID(),
                invoiceId,
                RiskLevel.HIGH,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC)
        );

        when(invoiceRepository.existsById(invoiceId)).thenReturn(true);
        when(recoveryRecommendationRepository.findByInvoiceIdOrderByCreatedAtDesc(invoiceId))
                .thenReturn(List.of(entity));

        List<RecoveryRecommendationResponse> responses = recoveryService.findByInvoiceId(invoiceId);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).invoiceId()).isEqualTo(invoiceId);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenListingRecommendationsForNonExistentInvoice() {
        UUID invoiceId = UUID.randomUUID();

        when(invoiceRepository.existsById(invoiceId)).thenReturn(false);

        assertThatThrownBy(() -> recoveryService.findByInvoiceId(invoiceId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");

        verify(recoveryRecommendationRepository, never()).findByInvoiceIdOrderByCreatedAtDesc(any());
    }

    @Test
    void shouldEnsureAnalyzeInvoiceMethodDoesNotHoldDatabaseTransactionDuringAiCall() throws NoSuchMethodException {
        Method analyzeMethod = RecoveryService.class.getMethod("analyzeInvoice", UUID.class);

        assertThat(RecoveryService.class.getAnnotation(Transactional.class)).isNull();
        assertThat(analyzeMethod.getAnnotation(Transactional.class)).isNull();
    }

    private OverdueInvoiceContext buildContext(
            UUID invoiceId,
            UUID customerId,
            InvoiceStatus status,
            OffsetDateTime dueDate,
            BigDecimal remainingBalance
    ) {
        return new OverdueInvoiceContext(
                invoiceId,
                customerId,
                "Maria Oliveira",
                new BigDecimal("500.00"),
                new BigDecimal("500.00").subtract(remainingBalance),
                remainingBalance,
                dueDate,
                5L,
                status,
                "Mensalidade",
                1L,
                List.of(),
                new CustomerPaymentHistorySummary(2L, 1L, 1L, 2L, 1L, 1L, new BigDecimal("500.00"))
        );
    }

    private RecoveryRecommendation buildRecommendation(
            UUID recommendationId,
            UUID invoiceId,
            RiskLevel riskLevel,
            OffsetDateTime createdAt
    ) {
        Customer customer = new Customer();
        customer.setId(UUID.randomUUID());
        customer.setName("Maria Oliveira");

        Invoice invoice = new Invoice();
        invoice.setId(invoiceId);
        invoice.setCustomer(customer);

        RecoveryRecommendation entity = new RecoveryRecommendation();
        entity.setId(recommendationId);
        entity.setInvoice(invoice);
        entity.setRiskLevel(riskLevel);
        entity.setRecommendation("Estratégia objetiva.");
        entity.setGeneratedMessage("Mensagem de cobrança.");
        entity.setCreatedAt(createdAt);
        return entity;
    }
}
