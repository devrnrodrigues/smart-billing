package com.devrenanrodrigues.smartbillingai.ai.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.CustomerSupportAccountProjection;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.repository.InvoicePaymentSummaryProjection;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import com.devrenanrodrigues.smartbillingai.payment.repository.SupportPaymentAttemptProjection;
import com.devrenanrodrigues.smartbillingai.support.security.AuthenticatedCustomerPrincipal;
import com.devrenanrodrigues.smartbillingai.support.security.UnauthorizedSupportAccessException;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

class CustomerSupportContextToolTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-08T12:00:00Z");
    private static final OffsetDateTime FIXED_NOW = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);

    private CustomerRepository customerRepository;
    private InvoiceRepository invoiceRepository;
    private PaymentRepository paymentRepository;
    private InvoicePublicCodeGenerator codeGenerator;
    private CustomerSupportContextTool contextTool;

    @BeforeEach
    void setUp() {
        customerRepository = mock(CustomerRepository.class);
        invoiceRepository = mock(InvoiceRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        codeGenerator = new InvoicePublicCodeGenerator();
        contextTool = new CustomerSupportContextTool(
                customerRepository,
                invoiceRepository,
                paymentRepository,
                codeGenerator,
                Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC)
        );
    }

    @Test
    void shouldBeAnnotatedWithReadOnlyTransactional() {
        Transactional transactional = CustomerSupportContextTool.class.getAnnotation(Transactional.class);

        assertThat(transactional).isNotNull();
        assertThat(transactional.readOnly()).isTrue();
    }

    @Test
    void shouldGuaranteeZeroPiiAndZeroUuidFieldsInSupportContextDtos() {
        Set<String> forbiddenFieldNames = Set.of(
                "customerId",
                "customerName",
                "firstName",
                "name",
                "email",
                "documentNumber",
                "cpf",
                "cnpj",
                "invoiceId",
                "paymentId",
                "id"
        );

        List<Class<?>> dtoClasses = List.of(
                CustomerSupportContext.class,
                CustomerAccountSummary.class,
                SupportInvoiceSnapshot.class,
                SupportPaymentSnapshot.class
        );

        for (Class<?> dtoClass : dtoClasses) {
            List<String> componentNames = Arrays.stream(dtoClass.getRecordComponents())
                    .map(RecordComponent::getName)
                    .toList();
            List<Class<?>> componentTypes = Arrays.stream(dtoClass.getRecordComponents())
                    .<Class<?>>map(RecordComponent::getType)
                    .toList();

            assertThat(componentNames).doesNotContainAnyElementsOf(forbiddenFieldNames);
            assertThat(componentTypes).doesNotContain(UUID.class);
        }
    }

    @Test
    void shouldRejectNullPrincipalOrNullCustomerId() {
        AuthenticatedCustomerPrincipal missingCustomerPrincipal = new AuthenticatedCustomerPrincipal(
                null,
                FIXED_INSTANT,
                FIXED_INSTANT.plusSeconds(900)
        );

        assertThatThrownBy(() -> contextTool.getCustomerSupportContext(null))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Identidade autenticada do cliente é obrigatória.");
        assertThatThrownBy(() -> contextTool.getCustomerSupportContext(missingCustomerPrincipal))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Identidade autenticada do cliente é obrigatória.");
    }

    @Test
    void shouldThrowResourceNotFoundWhenAuthenticatedCustomerDoesNotExist() {
        UUID customerId = UUID.randomUUID();
        when(customerRepository.existsById(customerId)).thenReturn(false);

        assertThatThrownBy(() -> contextTool.getCustomerSupportContext(principalFor(customerId)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Cliente não encontrado.");
    }

    @Test
    void shouldReturnEmptyZeroedContextWithoutExtraQueriesWhenCustomerHasNoInvoices() {
        UUID customerId = UUID.randomUUID();
        when(customerRepository.existsById(customerId)).thenReturn(true);
        when(invoiceRepository.summarizeAccountForSupport(customerId, FIXED_NOW))
                .thenReturn(accountProjection(0L, 0L, 0L, 0L, 0L, "0.00", "0.00", false, false));

        CustomerSupportContext context = contextTool.getCustomerSupportContext(principalFor(customerId));

        assertThat(context.accountSummary().totalInvoicesCount()).isZero();
        assertThat(context.accountSummary().totalOpenAmount()).isEqualByComparingTo("0.00");
        assertThat(context.invoices()).isEmpty();
        assertThat(context.invoicesTruncated()).isFalse();
        assertThat(context.paymentsTruncated()).isFalse();

        verify(invoiceRepository, never()).findOpenInvoicesForSupport(any(), any(), any());
        verify(invoiceRepository, never()).findHistoricalInvoicesForSupport(any(), any());
        verify(paymentRepository, never()).summarizeByInvoiceIdsForCustomer(any(), any());
        verify(paymentRepository, never()).findRecentByInvoiceIdsForCustomer(any(), any(), anyInt());
    }

    @Test
    void shouldComputeEffectiveStatusesRemainingBalancesAndDaysOverdueAccurately() {
        UUID customerId = UUID.randomUUID();
        UUID overduePendingId = UUID.randomUUID();
        UUID onTimePendingId = UUID.randomUUID();
        UUID paidId = UUID.randomUUID();

        Invoice overduePendingInvoice = buildInvoice(
                overduePendingId,
                "500.00",
                FIXED_NOW.minusDays(5),
                InvoiceStatus.PENDING,
                "Mensalidade Dezembro"
        );
        Invoice onTimePendingInvoice = buildInvoice(
                onTimePendingId,
                "300.00",
                FIXED_NOW.plusDays(10),
                InvoiceStatus.PENDING,
                "Mensalidade Janeiro"
        );
        Invoice paidInvoice = buildInvoice(
                paidId,
                "200.00",
                FIXED_NOW.minusDays(20),
                InvoiceStatus.PAID,
                "Mensalidade Novembro"
        );

        when(customerRepository.existsById(customerId)).thenReturn(true);
        when(invoiceRepository.summarizeAccountForSupport(customerId, FIXED_NOW))
                .thenReturn(accountProjection(3L, 2L, 1L, 1L, 0L, "650.00", "350.00", true, true));
        when(invoiceRepository.findOpenInvoicesForSupport(
                customerId,
                FIXED_NOW,
                PageRequest.of(0, CustomerSupportContextTool.MAX_OPEN_INVOICES)
        )).thenReturn(List.of(overduePendingInvoice, onTimePendingInvoice));
        when(invoiceRepository.findHistoricalInvoicesForSupport(
                customerId,
                PageRequest.of(0, CustomerSupportContextTool.MAX_HISTORICAL_INVOICES)
        )).thenReturn(List.of(paidInvoice));

        when(paymentRepository.summarizeByInvoiceIdsForCustomer(eq(customerId), any()))
                .thenReturn(List.of(
                        paymentSummary(overduePendingId, 2L, new BigDecimal("150.00")),
                        paymentSummary(onTimePendingId, 1L, null),
                        paymentSummary(paidId, 1L, new BigDecimal("200.00"))
                ));
        when(paymentRepository.findRecentByInvoiceIdsForCustomer(
                eq(customerId),
                any(),
                eq(CustomerSupportContextTool.MAX_PAYMENTS_PER_INVOICE)
        )).thenReturn(List.of(
                paymentAttempt(overduePendingId, "350.00", "CREDIT_CARD", "DECLINED", FIXED_INSTANT.minusSeconds(3600)),
                paymentAttempt(overduePendingId, "150.00", "PIX", "APPROVED", FIXED_INSTANT.minusSeconds(7200)),
                paymentAttempt(onTimePendingId, "300.00", "BOLETO", "PENDING", FIXED_INSTANT.minusSeconds(1800)),
                paymentAttempt(paidId, "200.00", "PIX", "APPROVED", FIXED_INSTANT.minusSeconds(86400))
        ));

        CustomerSupportContext context = contextTool.getCustomerSupportContext(principalFor(customerId));

        assertThat(context.invoicesTruncated()).isFalse();
        assertThat(context.paymentsTruncated()).isFalse();
        assertThat(context.invoices()).hasSize(3);

        SupportInvoiceSnapshot firstSnapshot = context.invoices().get(0);
        assertThat(firstSnapshot.invoiceCode()).isEqualTo(codeGenerator.generateCode(customerId, overduePendingId));
        assertThat(firstSnapshot.effectiveStatus()).isEqualTo(SupportInvoiceEffectiveStatus.OVERDUE);
        assertThat(firstSnapshot.daysOverdue()).isEqualTo(5L);
        assertThat(firstSnapshot.originalAmount()).isEqualByComparingTo("500.00");
        assertThat(firstSnapshot.approvedPaidAmount()).isEqualByComparingTo("150.00");
        assertThat(firstSnapshot.remainingBalance()).isEqualByComparingTo("350.00");
        assertThat(firstSnapshot.paymentAttempts()).hasSize(2);
        assertThat(firstSnapshot.paymentAttempts().get(0).status()).isEqualTo(PaymentStatus.DECLINED);

        SupportInvoiceSnapshot secondSnapshot = context.invoices().get(1);
        assertThat(secondSnapshot.effectiveStatus()).isEqualTo(SupportInvoiceEffectiveStatus.PENDING_ON_TIME);
        assertThat(secondSnapshot.daysOverdue()).isZero();
        assertThat(secondSnapshot.remainingBalance()).isEqualByComparingTo("300.00");

        SupportInvoiceSnapshot thirdSnapshot = context.invoices().get(2);
        assertThat(thirdSnapshot.effectiveStatus()).isEqualTo(SupportInvoiceEffectiveStatus.PAID);
        assertThat(thirdSnapshot.daysOverdue()).isZero();
        assertThat(thirdSnapshot.remainingBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void shouldEnforceGlobalFortyPaymentsBudgetAcrossSelectedInvoices() {
        UUID customerId = UUID.randomUUID();
        List<Invoice> tenOpenInvoices = new ArrayList<>();
        List<InvoicePaymentSummaryProjection> summaries = new ArrayList<>();
        List<SupportPaymentAttemptProjection> attempts = new ArrayList<>();

        for (int i = 0; i < 10; i++) {
            UUID invoiceId = UUID.randomUUID();
            tenOpenInvoices.add(buildInvoice(
                    invoiceId,
                    "100.00",
                    FIXED_NOW.minusDays(10 - i),
                    InvoiceStatus.OVERDUE,
                    "Fatura " + i
            ));
            summaries.add(paymentSummary(invoiceId, 5L, BigDecimal.ZERO));
            for (int j = 0; j < 5; j++) {
                attempts.add(paymentAttempt(
                        invoiceId,
                        "100.00",
                        "CREDIT_CARD",
                        "DECLINED",
                        FIXED_INSTANT.minusSeconds((i * 10L) + j)
                ));
            }
        }

        when(customerRepository.existsById(customerId)).thenReturn(true);
        when(invoiceRepository.summarizeAccountForSupport(customerId, FIXED_NOW))
                .thenReturn(accountProjection(16L, 16L, 16L, 0L, 0L, "1600.00", "1600.00", false, true));
        when(invoiceRepository.findOpenInvoicesForSupport(any(), any(), any())).thenReturn(tenOpenInvoices);
        when(paymentRepository.summarizeByInvoiceIdsForCustomer(eq(customerId), any())).thenReturn(summaries);
        when(paymentRepository.findRecentByInvoiceIdsForCustomer(eq(customerId), any(), anyInt())).thenReturn(attempts);

        CustomerSupportContext context = contextTool.getCustomerSupportContext(principalFor(customerId));

        int totalIncludedPayments = context.invoices().stream()
                .mapToInt(inv -> inv.paymentAttempts().size())
                .sum();

        assertThat(totalIncludedPayments).isEqualTo(CustomerSupportContextTool.MAX_TOTAL_PAYMENTS);
        assertThat(context.invoicesTruncated()).isTrue();
        assertThat(context.paymentsTruncated()).isTrue();
        assertThat(context.invoices().get(8).paymentAttempts()).isEmpty();
        assertThat(context.invoices().get(8).hasMorePaymentAttempts()).isTrue();
    }

    private AuthenticatedCustomerPrincipal principalFor(UUID customerId) {
        return new AuthenticatedCustomerPrincipal(customerId, FIXED_INSTANT, FIXED_INSTANT.plusSeconds(900));
    }

    private Invoice buildInvoice(
            UUID id,
            String amount,
            OffsetDateTime dueDate,
            InvoiceStatus status,
            String description
    ) {
        Invoice invoice = new Invoice();
        invoice.setId(id);
        invoice.setAmount(new BigDecimal(amount));
        invoice.setDueDate(dueDate);
        invoice.setStatus(status);
        invoice.setDescription(description);
        return invoice;
    }

    private CustomerSupportAccountProjection accountProjection(
            long total,
            long open,
            long overdue,
            long paid,
            long cancelled,
            String totalOpenAmount,
            String totalOverdueAmount,
            boolean hasPendingPayment,
            boolean hasDeclinedPayment
    ) {
        return new CustomerSupportAccountProjection() {
            @Override
            public long getTotalInvoicesCount() {
                return total;
            }

            @Override
            public long getOpenInvoicesCount() {
                return open;
            }

            @Override
            public long getOverdueInvoicesCount() {
                return overdue;
            }

            @Override
            public long getPaidInvoicesCount() {
                return paid;
            }

            @Override
            public long getCancelledInvoicesCount() {
                return cancelled;
            }

            @Override
            public BigDecimal getTotalOpenAmount() {
                return new BigDecimal(totalOpenAmount);
            }

            @Override
            public BigDecimal getTotalOverdueAmount() {
                return new BigDecimal(totalOverdueAmount);
            }

            @Override
            public boolean getHasPendingPaymentUnderProcessing() {
                return hasPendingPayment;
            }

            @Override
            public boolean getHasRecentDeclinedPayment() {
                return hasDeclinedPayment;
            }
        };
    }

    private InvoicePaymentSummaryProjection paymentSummary(UUID invoiceId, long count, BigDecimal approvedAmount) {
        return new InvoicePaymentSummaryProjection() {
            @Override
            public UUID getInvoiceId() {
                return invoiceId;
            }

            @Override
            public long getTotalAttemptsCount() {
                return count;
            }

            @Override
            public BigDecimal getApprovedAmount() {
                return approvedAmount;
            }
        };
    }

    private SupportPaymentAttemptProjection paymentAttempt(
            UUID invoiceId,
            String amount,
            String method,
            String status,
            Instant transactionDate
    ) {
        return new SupportPaymentAttemptProjection() {
            @Override
            public UUID getInvoiceId() {
                return invoiceId;
            }

            @Override
            public BigDecimal getAmount() {
                return new BigDecimal(amount);
            }

            @Override
            public String getPaymentMethod() {
                return method;
            }

            @Override
            public String getStatus() {
                return status;
            }

            @Override
            public Instant getTransactionDate() {
                return transactionDate;
            }
        };
    }
}
