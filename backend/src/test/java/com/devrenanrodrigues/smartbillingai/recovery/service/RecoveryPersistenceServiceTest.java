package com.devrenanrodrigues.smartbillingai.recovery.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class RecoveryPersistenceServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-15T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock
    private InvoiceRepository invoiceRepository;

    @Mock
    private BillingContextTool billingContextTool;

    @Mock
    private RecoveryRecommendationRepository recoveryRecommendationRepository;

    private RecoveryPersistenceService persistenceService;

    @BeforeEach
    void setUp() {
        RecoveryEligibilityValidator validator = new RecoveryEligibilityValidator(FIXED_CLOCK);
        persistenceService = new RecoveryPersistenceService(
                invoiceRepository,
                billingContextTool,
                validator,
                recoveryRecommendationRepository
        );
    }

    @Test
    void shouldLockInvoiceRevalidateEligibilityAndPersistRecommendation() {
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID recommendationId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, customerId, InvoiceStatus.OVERDUE);
        OverdueInvoiceContext refreshedContext = buildContext(
                invoiceId,
                customerId,
                InvoiceStatus.OVERDUE,
                new BigDecimal("350.00")
        );
        RecoveryAiOutput aiOutput = new RecoveryAiOutput(
                RiskLevel.HIGH,
                "Acionar equipe de cobrança.",
                "Olá Maria Oliveira, sua fatura segue em aberto."
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(refreshedContext);
        when(recoveryRecommendationRepository.saveAndFlush(any(RecoveryRecommendation.class)))
                .thenAnswer(invocation -> {
                    RecoveryRecommendation saved = invocation.getArgument(0);
                    saved.setId(recommendationId);
                    saved.setCreatedAt(OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC));
                    return saved;
                });

        RecoveryRecommendationResponse response = persistenceService.saveValidatedRecommendation(invoiceId, aiOutput);

        ArgumentCaptor<RecoveryRecommendation> captor = ArgumentCaptor.forClass(RecoveryRecommendation.class);
        verify(recoveryRecommendationRepository).saveAndFlush(captor.capture());

        RecoveryRecommendation captured = captor.getValue();
        assertThat(captured.getInvoice()).isEqualTo(invoice);
        assertThat(captured.getRiskLevel()).isEqualTo(RiskLevel.HIGH);
        assertThat(captured.getRecommendation()).isEqualTo("Acionar equipe de cobrança.");
        assertThat(captured.getGeneratedMessage()).isEqualTo("Olá Maria Oliveira, sua fatura segue em aberto.");

        assertThat(response.id()).isEqualTo(recommendationId);
        assertThat(response.invoiceId()).isEqualTo(invoiceId);
        assertThat(response.customerId()).isEqualTo(customerId);
        assertThat(response.customerName()).isEqualTo("Maria Oliveira");
        assertThat(response.riskLevel()).isEqualTo(RiskLevel.HIGH);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenInvoiceNotFoundDuringPersistence() {
        UUID invoiceId = UUID.randomUUID();
        RecoveryAiOutput aiOutput = new RecoveryAiOutput(RiskLevel.LOW, "Rec", "Msg");

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> persistenceService.saveValidatedRecommendation(invoiceId, aiOutput))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");

        verify(recoveryRecommendationRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldRejectPersistenceWhenInvoiceBecamePaidDuringAiExecution() {
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, customerId, InvoiceStatus.PAID);
        OverdueInvoiceContext paidContext = buildContext(invoiceId, customerId, InvoiceStatus.PAID, BigDecimal.ZERO);
        RecoveryAiOutput aiOutput = new RecoveryAiOutput(RiskLevel.MEDIUM, "Rec", "Msg");

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(paidContext);

        assertThatThrownBy(() -> persistenceService.saveValidatedRecommendation(invoiceId, aiOutput))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível gerar recomendação de recuperação para uma fatura já paga.");

        verify(recoveryRecommendationRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldRejectPersistenceWhenInvoiceBecameCancelledDuringAiExecution() {
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, customerId, InvoiceStatus.CANCELLED);
        OverdueInvoiceContext cancelledContext = buildContext(
                invoiceId,
                customerId,
                InvoiceStatus.CANCELLED,
                new BigDecimal("350.00")
        );
        RecoveryAiOutput aiOutput = new RecoveryAiOutput(RiskLevel.MEDIUM, "Rec", "Msg");

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(cancelledContext);

        assertThatThrownBy(() -> persistenceService.saveValidatedRecommendation(invoiceId, aiOutput))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível gerar recomendação de recuperação para uma fatura cancelada.");

        verify(recoveryRecommendationRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldPropagateDataIntegrityViolationOnPersistenceFailure() {
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, customerId, InvoiceStatus.OVERDUE);
        OverdueInvoiceContext context = buildContext(
                invoiceId,
                customerId,
                InvoiceStatus.OVERDUE,
                new BigDecimal("350.00")
        );
        RecoveryAiOutput aiOutput = new RecoveryAiOutput(RiskLevel.HIGH, "Rec", "Msg");

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);
        when(recoveryRecommendationRepository.saveAndFlush(any(RecoveryRecommendation.class)))
                .thenThrow(new DataIntegrityViolationException("database error"));

        assertThatThrownBy(() -> persistenceService.saveValidatedRecommendation(invoiceId, aiOutput))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldAnnotateSaveMethodWithWriteTransactional() throws NoSuchMethodException {
        Method saveMethod = RecoveryPersistenceService.class.getMethod(
                "saveValidatedRecommendation",
                UUID.class,
                RecoveryAiOutput.class
        );
        Transactional transactional = saveMethod.getAnnotation(Transactional.class);

        assertThat(transactional).isNotNull();
        assertThat(transactional.readOnly()).isFalse();
    }

    private Invoice buildInvoice(UUID invoiceId, UUID customerId, InvoiceStatus status) {
        Customer customer = new Customer();
        customer.setId(customerId);
        customer.setName("Maria Oliveira");

        Invoice invoice = new Invoice();
        invoice.setId(invoiceId);
        invoice.setCustomer(customer);
        invoice.setStatus(status);
        return invoice;
    }

    private OverdueInvoiceContext buildContext(
            UUID invoiceId,
            UUID customerId,
            InvoiceStatus status,
            BigDecimal remainingBalance
    ) {
        return new OverdueInvoiceContext(
                invoiceId,
                customerId,
                "Maria Oliveira",
                new BigDecimal("500.00"),
                new BigDecimal("500.00").subtract(remainingBalance),
                remainingBalance,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(7),
                7L,
                status,
                "Mensalidade",
                1L,
                List.of(),
                new CustomerPaymentHistorySummary(1L, 0L, 1L, 1L, 0L, 1L, BigDecimal.ZERO)
        );
    }
}
