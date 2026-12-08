package com.devrenanrodrigues.smartbillingai.ai.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceReconciliationProjection;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReconciliationContextToolTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-08T16:00:00Z");

    private InvoiceRepository invoiceRepository;
    private ReconciliationContextTool tool;

    @BeforeEach
    void setUp() {
        invoiceRepository = mock(InvoiceRepository.class);
        tool = new ReconciliationContextTool(invoiceRepository, Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC));
    }

    @Test
    void shouldReturnZeroedContextWhenNoInvoicesExist() {
        when(invoiceRepository.findInvoiceReconciliationSummaries()).thenReturn(List.of());

        ReconciliationContext context = tool.getReconciliationContext();

        assertThat(context.generatedAt()).isEqualTo(OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC));
        assertThat(context.totalInvoices()).isZero();
        assertThat(context.reconciledInvoices()).isZero();
        assertThat(context.divergentInvoices()).isZero();
        assertThat(context.totalDivergences()).isZero();
        assertThat(context.totalBilledAmount()).isEqualByComparingTo("0.00");
        assertThat(context.totalApprovedPaidAmount()).isEqualByComparingTo("0.00");
        assertThat(context.divergences()).isEmpty();
    }

    @Test
    void shouldDetectAllDeterministicDivergenceTypesAccurately() {
        InvoiceReconciliationProjection validPaid = projection("PAID", "200.00", "200.00", 1L, 0L, 0L, 0L);
        InvoiceReconciliationProjection paidUnderpaid = projection("PAID", "500.00", "300.00", 1L, 0L, 1L, 0L);
        InvoiceReconciliationProjection overpaid = projection("PAID", "400.00", "550.00", 2L, 0L, 0L, 0L);
        InvoiceReconciliationProjection cancelledWithApproved = projection("CANCELLED", "150.00", "150.00", 1L, 0L, 0L, 0L);
        InvoiceReconciliationProjection openFullyPaid = projection("PENDING", "300.00", "300.00", 1L, 0L, 0L, 0L);

        when(invoiceRepository.findInvoiceReconciliationSummaries()).thenReturn(List.of(
                validPaid,
                paidUnderpaid,
                overpaid,
                cancelledWithApproved,
                openFullyPaid
        ));

        ReconciliationContext context = tool.getReconciliationContext();

        assertThat(context.totalInvoices()).isEqualTo(5L);
        assertThat(context.reconciledInvoices()).isEqualTo(1L);
        assertThat(context.divergentInvoices()).isEqualTo(4L);
        assertThat(context.totalDivergences()).isEqualTo(4L);
        assertThat(context.paidWithoutSufficientPaymentCount()).isEqualTo(1L);
        assertThat(context.overpaidInvoiceCount()).isEqualTo(1L);
        assertThat(context.cancelledWithApprovedPaymentCount()).isEqualTo(1L);
        assertThat(context.openInvoiceFullyPaidCount()).isEqualTo(1L);
        assertThat(context.totalBilledAmount()).isEqualByComparingTo("1550.00");
        assertThat(context.totalApprovedPaidAmount()).isEqualByComparingTo("1500.00");
        assertThat(context.divergencesTruncated()).isFalse();
        assertThat(context.divergences()).hasSize(4);

        assertThat(context.divergences().get(0).divergenceType())
                .isEqualTo(ReconciliationDivergenceType.PAID_WITHOUT_SUFFICIENT_APPROVED_PAYMENTS);
        assertThat(context.divergences().get(0).differenceAmount()).isEqualByComparingTo("-200.00");

        assertThat(context.divergences().get(1).divergenceType())
                .isEqualTo(ReconciliationDivergenceType.OVERPAID_INVOICE);
        assertThat(context.divergences().get(1).differenceAmount()).isEqualByComparingTo("150.00");

        assertThat(context.divergences().get(2).divergenceType())
                .isEqualTo(ReconciliationDivergenceType.CANCELLED_WITH_APPROVED_PAYMENTS);

        assertThat(context.divergences().get(3).divergenceType())
                .isEqualTo(ReconciliationDivergenceType.OPEN_INVOICE_FULLY_PAID);
        assertThat(context.divergences().get(3).invoiceStatus()).isEqualTo(InvoiceStatus.PENDING);
    }

    @Test
    void shouldTruncateDivergenceListToMaximumLimitWhilePreservingGlobalCounts() {
        List<InvoiceReconciliationProjection> projections = new ArrayList<>();
        int totalDivergent = ReconciliationContextTool.MAX_DIVERGENCES_IN_CONTEXT + 5;
        for (int i = 0; i < totalDivergent; i++) {
            projections.add(projection("PAID", "100.00", "0.00", 0L, 0L, 0L, 0L));
        }

        when(invoiceRepository.findInvoiceReconciliationSummaries()).thenReturn(projections);

        ReconciliationContext context = tool.getReconciliationContext();

        assertThat(context.totalInvoices()).isEqualTo(totalDivergent);
        assertThat(context.divergentInvoices()).isEqualTo(totalDivergent);
        assertThat(context.totalDivergences()).isEqualTo(totalDivergent);
        assertThat(context.divergencesTruncated()).isTrue();
        assertThat(context.divergences()).hasSize(ReconciliationContextTool.MAX_DIVERGENCES_IN_CONTEXT);
    }

    private InvoiceReconciliationProjection projection(
            String status,
            String invoiceAmount,
            String approvedAmount,
            long approvedCount,
            long pendingCount,
            long declinedCount,
            long refundedCount
    ) {
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        return new InvoiceReconciliationProjection() {
            @Override
            public UUID getInvoiceId() {
                return invoiceId;
            }

            @Override
            public UUID getCustomerId() {
                return customerId;
            }

            @Override
            public String getInvoiceStatus() {
                return status;
            }

            @Override
            public BigDecimal getInvoiceAmount() {
                return new BigDecimal(invoiceAmount);
            }

            @Override
            public BigDecimal getApprovedPaidAmount() {
                return new BigDecimal(approvedAmount);
            }

            @Override
            public long getApprovedPaymentsCount() {
                return approvedCount;
            }

            @Override
            public long getPendingPaymentsCount() {
                return pendingCount;
            }

            @Override
            public long getDeclinedPaymentsCount() {
                return declinedCount;
            }

            @Override
            public long getRefundedPaymentsCount() {
                return refundedCount;
            }
        };
    }
}
