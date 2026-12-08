package com.devrenanrodrigues.smartbillingai.ai.tool;

import static org.assertj.core.api.Assertions.assertThat;

import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.payment.entity.Payment;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class PaymentAnalyticsToolIntegrationTest {

    @Autowired
    private PaymentAnalyticsTool paymentAnalyticsTool;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private InvoiceRepository invoiceRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    private final List<UUID> createdPaymentIds = new ArrayList<>();
    private final List<UUID> createdInvoiceIds = new ArrayList<>();
    private final List<UUID> createdCustomerIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestRecords() {
        if (!createdPaymentIds.isEmpty()) {
            paymentRepository.deleteAllById(createdPaymentIds);
            createdPaymentIds.clear();
        }
        if (!createdInvoiceIds.isEmpty()) {
            invoiceRepository.deleteAllById(createdInvoiceIds);
            createdInvoiceIds.clear();
        }
        if (!createdCustomerIds.isEmpty()) {
            customerRepository.deleteAllById(createdCustomerIds);
            createdCustomerIds.clear();
        }
    }

    @Test
    void shouldAggregateDailyPaymentMetricsNormalizedMethodsAndFailurePatternsInPostgresql() {
        OffsetDateTime periodStart = OffsetDateTime.of(2024, 5, 16, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime periodEnd = OffsetDateTime.of(2024, 5, 30, 23, 59, 59, 0, ZoneOffset.UTC);

        Customer customer = persistCustomer("Empresa Sigilosa Ltda");
        Invoice currentInvoice = persistInvoice(
                customer,
                new BigDecimal("1000.00"),
                OffsetDateTime.of(2024, 6, 10, 0, 0, 0, 0, ZoneOffset.UTC),
                InvoiceStatus.PENDING
        );
        Invoice overdueInvoice = persistInvoice(
                customer,
                new BigDecimal("600.00"),
                OffsetDateTime.of(2024, 5, 10, 0, 0, 0, 0, ZoneOffset.UTC),
                InvoiceStatus.OVERDUE
        );

        persistPayment(currentInvoice, new BigDecimal("200.00"), "PIX", PaymentStatus.APPROVED, periodStart.minusDays(5));
        persistPayment(currentInvoice, new BigDecimal("200.00"), "PIX", PaymentStatus.APPROVED, periodStart.minusDays(4));
        persistPayment(currentInvoice, new BigDecimal("200.00"), "PIX", PaymentStatus.APPROVED, periodStart.minusDays(3));
        persistPayment(currentInvoice, new BigDecimal("200.00"), "PIX", PaymentStatus.APPROVED, periodStart.minusDays(2));
        persistPayment(currentInvoice, new BigDecimal("200.00"), "CREDIT_CARD", PaymentStatus.DECLINED, periodStart.minusDays(1));

        persistPayment(currentInvoice, new BigDecimal("300.00"), "  pix ", PaymentStatus.APPROVED, periodStart.plusDays(1));
        persistPayment(currentInvoice, new BigDecimal("200.00"), "PIX", PaymentStatus.APPROVED, periodStart.plusDays(2));
        persistPayment(currentInvoice, new BigDecimal("100.00"), "pix", PaymentStatus.APPROVED, periodStart.plusDays(3));
        persistPayment(currentInvoice, new BigDecimal("150.00"), "credit_card", PaymentStatus.PENDING, periodStart.plusDays(3));
        persistPayment(currentInvoice, new BigDecimal("100.00"), "CREDIT_CARD", PaymentStatus.REFUNDED, periodStart.plusDays(4));
        persistPayment(overdueInvoice, new BigDecimal("250.00"), " credit_card ", PaymentStatus.DECLINED, periodStart.plusDays(5));
        persistPayment(overdueInvoice, new BigDecimal("250.00"), "CREDIT_CARD", PaymentStatus.DECLINED, periodStart.plusDays(6));
        persistPayment(currentInvoice, new BigDecimal("120.00"), "CREDIT_CARD", PaymentStatus.DECLINED, periodStart.plusDays(7));

        PaymentAnalyticsContext context = paymentAnalyticsTool.getAnalyticsContext(
                new PaymentAnalyticsQuery(periodStart, periodEnd, null)
        );

        assertThat(context.trendGranularity()).isEqualTo(PaymentTrendGranularity.DAILY);
        assertThat(context.sampleConfidence()).isEqualTo(SampleConfidenceLevel.SUFFICIENT);
        assertThat(context.totalTransactions()).isEqualTo(8L);
        assertThat(context.decidedTransactions()).isEqualTo(6L);
        assertThat(context.approvedCount()).isEqualTo(3L);
        assertThat(context.declinedCount()).isEqualTo(3L);
        assertThat(context.pendingCount()).isEqualTo(1L);
        assertThat(context.refundedCount()).isEqualTo(1L);
        assertThat(context.approvalRate()).isEqualByComparingTo("50.00");
        assertThat(context.declineRate()).isEqualByComparingTo("50.00");
        assertThat(context.refundRate()).isEqualByComparingTo("25.00");
        assertThat(context.pendingRate()).isEqualByComparingTo("12.50");
        assertThat(context.approvedVolume()).isEqualByComparingTo("600.00");
        assertThat(context.declinedVolume()).isEqualByComparingTo("620.00");
        assertThat(context.averageTicketApproved()).isEqualByComparingTo("200.00");

        assertThat(context.methodMetrics())
                .extracting(PaymentMethodMetrics::paymentMethod)
                .containsExactlyInAnyOrder("PIX", "CREDIT_CARD");
        PaymentMethodMetrics pixMetrics = context.methodMetrics().stream()
                .filter(m -> m.paymentMethod().equals("PIX"))
                .findFirst()
                .orElseThrow();
        assertThat(pixMetrics.totalCount()).isEqualTo(3L);
        assertThat(pixMetrics.approvalRate()).isEqualByComparingTo("100.00");
        assertThat(pixMetrics.volumeSharePercent()).isEqualByComparingTo("100.00");

        assertThat(context.trendBuckets()).hasSize(7);
        assertThat(context.failurePatterns().invoicesWithRepeatedDeclinesCount()).isEqualTo(1L);
        assertThat(context.failurePatterns().declinesOnOverdueInvoicesCount()).isEqualTo(2L);
        assertThat(context.failurePatterns().declinesOnOverdueInvoicesSharePercent()).isEqualByComparingTo("66.67");
        assertThat(context.failurePatterns().highestDeclineRateMethod()).isEqualTo("CREDIT_CARD");
        assertThat(context.failurePatterns().highestDeclineRate()).isEqualByComparingTo("100.00");

        assertThat(context.periodComparison().previousDecidedTransactions()).isEqualTo(5L);
        assertThat(context.periodComparison().previousApprovalRate()).isEqualByComparingTo("80.00");
        assertThat(context.periodComparison().approvalRateDeltaPp()).isEqualByComparingTo("-30.00");
        assertThat(context.periodComparison().approvedVolumeDeltaPercent()).isEqualByComparingTo("-25.00");
        assertThat(context.trendDirection()).isEqualTo(PaymentTrendDirection.DEGRADING);

        assertThat(context.toString()).doesNotContain(
                customer.getName(),
                customer.getEmail(),
                customer.getDocumentNumber(),
                customer.getId().toString(),
                currentInvoice.getId().toString(),
                overdueInvoice.getId().toString()
        );
    }

    @Test
    void shouldFilterByNormalizedPaymentMethodAndUseWeeklyGranularityOver31DaysInPostgresql() {
        OffsetDateTime periodStart = OffsetDateTime.of(2024, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime periodEnd = OffsetDateTime.of(2024, 3, 1, 0, 0, 0, 0, ZoneOffset.UTC);

        Customer customer = persistCustomer("Cliente Filtro Semanal");
        Invoice invoice = persistInvoice(
                customer,
                new BigDecimal("1000.00"),
                OffsetDateTime.of(2024, 4, 1, 0, 0, 0, 0, ZoneOffset.UTC),
                InvoiceStatus.PENDING
        );

        persistPayment(invoice, new BigDecimal("100.00"), "pix", PaymentStatus.APPROVED, periodStart.plusDays(2));
        persistPayment(invoice, new BigDecimal("200.00"), " PIX ", PaymentStatus.APPROVED, periodStart.plusDays(16));
        persistPayment(invoice, new BigDecimal("500.00"), "CREDIT_CARD", PaymentStatus.DECLINED, periodStart.plusDays(20));

        PaymentAnalyticsContext context = paymentAnalyticsTool.getAnalyticsContext(
                new PaymentAnalyticsQuery(periodStart, periodEnd, "  pix  ")
        );

        assertThat(context.appliedPaymentMethodFilter()).isEqualTo("PIX");
        assertThat(context.trendGranularity()).isEqualTo(PaymentTrendGranularity.WEEKLY);
        assertThat(context.totalTransactions()).isEqualTo(2L);
        assertThat(context.approvedCount()).isEqualTo(2L);
        assertThat(context.declinedCount()).isZero();
        assertThat(context.approvedVolume()).isEqualByComparingTo("300.00");
        assertThat(context.methodMetrics()).hasSize(1);
        assertThat(context.methodMetrics().get(0).paymentMethod()).isEqualTo("PIX");
        assertThat(context.trendBuckets()).hasSize(2);
    }

    @Test
    void shouldReturnSafeZeroedContextWhenNoPaymentsExistInPeriod() {
        OffsetDateTime periodStart = OffsetDateTime.of(2020, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime periodEnd = OffsetDateTime.of(2020, 1, 15, 0, 0, 0, 0, ZoneOffset.UTC);

        PaymentAnalyticsContext context = paymentAnalyticsTool.getAnalyticsContext(
                new PaymentAnalyticsQuery(periodStart, periodEnd, null)
        );

        assertThat(context.totalTransactions()).isZero();
        assertThat(context.decidedTransactions()).isZero();
        assertThat(context.approvalRate()).isEqualByComparingTo("0.00");
        assertThat(context.declineRate()).isEqualByComparingTo("0.00");
        assertThat(context.sampleConfidence()).isEqualTo(SampleConfidenceLevel.LOW_SAMPLE);
        assertThat(context.trendDirection()).isEqualTo(PaymentTrendDirection.INSUFFICIENT_DATA);
        assertThat(context.methodMetrics()).isEmpty();
        assertThat(context.trendBuckets()).isEmpty();
        assertThat(context.periodComparison().approvalRateDeltaPp()).isNull();
        assertThat(context.periodComparison().approvedVolumeDeltaPercent()).isNull();
    }

    private Customer persistCustomer(String name) {
        String suffix = UUID.randomUUID().toString();
        Customer customer = new Customer();
        customer.setName(name);
        customer.setEmail("analytics-" + suffix + "@empresa.com.br");
        customer.setDocumentNumber(suffix.replace("-", "").substring(0, 14));
        Customer saved = customerRepository.saveAndFlush(customer);
        createdCustomerIds.add(saved.getId());
        return saved;
    }

    private Invoice persistInvoice(
            Customer customer,
            BigDecimal amount,
            OffsetDateTime dueDate,
            InvoiceStatus status
    ) {
        Invoice invoice = new Invoice();
        invoice.setCustomer(customer);
        invoice.setAmount(amount);
        invoice.setDueDate(dueDate);
        invoice.setStatus(status);
        invoice.setDescription("Fatura teste analytics");
        Invoice saved = invoiceRepository.saveAndFlush(invoice);
        createdInvoiceIds.add(saved.getId());
        return saved;
    }

    private Payment persistPayment(
            Invoice invoice,
            BigDecimal amount,
            String method,
            PaymentStatus status,
            OffsetDateTime transactionDate
    ) {
        Payment payment = new Payment();
        payment.setInvoice(invoice);
        payment.setAmount(amount);
        payment.setPaymentMethod(method);
        payment.setStatus(status);
        payment.setTransactionDate(transactionDate);
        Payment saved = paymentRepository.saveAndFlush(payment);
        createdPaymentIds.add(saved.getId());
        return saved;
    }
}
