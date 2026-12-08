package com.devrenanrodrigues.smartbillingai.ai.tool;

import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceReconciliationProjection;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Transactional(readOnly = true)
public class ReconciliationContextTool {

    public static final int MAX_DIVERGENCES_IN_CONTEXT = 50;

    private static final int SCALE = 2;
    private static final BigDecimal ZERO_SCALED = BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP);

    private final InvoiceRepository invoiceRepository;
    private final Clock clock;

    @Autowired
    public ReconciliationContextTool(InvoiceRepository invoiceRepository) {
        this(invoiceRepository, Clock.systemDefaultZone());
    }

    ReconciliationContextTool(InvoiceRepository invoiceRepository, Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.clock = clock;
    }

    public ReconciliationContext getReconciliationContext() {
        OffsetDateTime generatedAt = OffsetDateTime.now(clock);
        List<InvoiceReconciliationProjection> projections = invoiceRepository.findInvoiceReconciliationSummaries();

        if (projections.isEmpty()) {
            return new ReconciliationContext(
                    generatedAt,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    ZERO_SCALED,
                    ZERO_SCALED,
                    false,
                    List.of()
            );
        }

        long totalInvoices = projections.size();
        long divergentInvoices = 0L;
        long totalDivergences = 0L;
        long paidWithoutSufficientPaymentCount = 0L;
        long overpaidInvoiceCount = 0L;
        long cancelledWithApprovedPaymentCount = 0L;
        long openInvoiceFullyPaidCount = 0L;
        BigDecimal totalBilledAmount = ZERO_SCALED;
        BigDecimal totalApprovedPaidAmount = ZERO_SCALED;
        List<ReconciliationDivergence> boundedDivergences = new ArrayList<>();
        boolean divergencesTruncated = false;

        for (InvoiceReconciliationProjection projection : projections) {
            InvoiceStatus status = InvoiceStatus.valueOf(projection.getInvoiceStatus());
            BigDecimal invoiceAmount = scale(projection.getInvoiceAmount());
            BigDecimal approvedPaidAmount = scale(projection.getApprovedPaidAmount());
            BigDecimal differenceAmount = approvedPaidAmount.subtract(invoiceAmount).setScale(SCALE, RoundingMode.HALF_UP);

            totalBilledAmount = totalBilledAmount.add(invoiceAmount);
            totalApprovedPaidAmount = totalApprovedPaidAmount.add(approvedPaidAmount);

            List<ReconciliationDivergence> invoiceDivergences = detectDivergences(
                    projection,
                    status,
                    invoiceAmount,
                    approvedPaidAmount,
                    differenceAmount
            );

            if (!invoiceDivergences.isEmpty()) {
                divergentInvoices++;
                totalDivergences += invoiceDivergences.size();
            }

            for (ReconciliationDivergence divergence : invoiceDivergences) {
                switch (divergence.divergenceType()) {
                    case PAID_WITHOUT_SUFFICIENT_APPROVED_PAYMENTS -> paidWithoutSufficientPaymentCount++;
                    case OVERPAID_INVOICE -> overpaidInvoiceCount++;
                    case CANCELLED_WITH_APPROVED_PAYMENTS -> cancelledWithApprovedPaymentCount++;
                    case OPEN_INVOICE_FULLY_PAID -> openInvoiceFullyPaidCount++;
                }

                if (boundedDivergences.size() < MAX_DIVERGENCES_IN_CONTEXT) {
                    boundedDivergences.add(divergence);
                } else {
                    divergencesTruncated = true;
                }
            }
        }

        long reconciledInvoices = totalInvoices - divergentInvoices;

        return new ReconciliationContext(
                generatedAt,
                totalInvoices,
                reconciledInvoices,
                divergentInvoices,
                totalDivergences,
                paidWithoutSufficientPaymentCount,
                overpaidInvoiceCount,
                cancelledWithApprovedPaymentCount,
                openInvoiceFullyPaidCount,
                totalBilledAmount.setScale(SCALE, RoundingMode.HALF_UP),
                totalApprovedPaidAmount.setScale(SCALE, RoundingMode.HALF_UP),
                divergencesTruncated,
                boundedDivergences
        );
    }

    private List<ReconciliationDivergence> detectDivergences(
            InvoiceReconciliationProjection projection,
            InvoiceStatus status,
            BigDecimal invoiceAmount,
            BigDecimal approvedPaidAmount,
            BigDecimal differenceAmount
    ) {
        List<ReconciliationDivergence> divergences = new ArrayList<>();

        if (status == InvoiceStatus.PAID && approvedPaidAmount.compareTo(invoiceAmount) < 0) {
            divergences.add(buildDivergence(
                    projection,
                    status,
                    invoiceAmount,
                    approvedPaidAmount,
                    differenceAmount,
                    ReconciliationDivergenceType.PAID_WITHOUT_SUFFICIENT_APPROVED_PAYMENTS,
                    "Fatura marcada como PAID com soma de pagamentos aprovados inferior ao valor da fatura."
            ));
        }

        if (approvedPaidAmount.compareTo(invoiceAmount) > 0) {
            divergences.add(buildDivergence(
                    projection,
                    status,
                    invoiceAmount,
                    approvedPaidAmount,
                    differenceAmount,
                    ReconciliationDivergenceType.OVERPAID_INVOICE,
                    "Fatura possui soma de pagamentos aprovados superior ao valor faturado."
            ));
        }

        if (status == InvoiceStatus.CANCELLED && projection.getApprovedPaymentsCount() > 0L) {
            divergences.add(buildDivergence(
                    projection,
                    status,
                    invoiceAmount,
                    approvedPaidAmount,
                    differenceAmount,
                    ReconciliationDivergenceType.CANCELLED_WITH_APPROVED_PAYMENTS,
                    "Fatura CANCELLED possui pagamentos com status APPROVED vinculados."
            ));
        }

        if ((status == InvoiceStatus.PENDING || status == InvoiceStatus.OVERDUE)
                && approvedPaidAmount.compareTo(invoiceAmount) >= 0) {
            divergences.add(buildDivergence(
                    projection,
                    status,
                    invoiceAmount,
                    approvedPaidAmount,
                    differenceAmount,
                    ReconciliationDivergenceType.OPEN_INVOICE_FULLY_PAID,
                    "Fatura em aberto (" + status.name() + ") possui pagamentos aprovados suficientes para quitação."
            ));
        }

        return divergences;
    }

    private ReconciliationDivergence buildDivergence(
            InvoiceReconciliationProjection projection,
            InvoiceStatus status,
            BigDecimal invoiceAmount,
            BigDecimal approvedPaidAmount,
            BigDecimal differenceAmount,
            ReconciliationDivergenceType divergenceType,
            String description
    ) {
        return new ReconciliationDivergence(
                projection.getInvoiceId(),
                projection.getCustomerId(),
                status,
                invoiceAmount,
                approvedPaidAmount,
                differenceAmount,
                projection.getApprovedPaymentsCount(),
                projection.getPendingPaymentsCount(),
                projection.getDeclinedPaymentsCount(),
                projection.getRefundedPaymentsCount(),
                divergenceType,
                description
        );
    }

    private BigDecimal scale(BigDecimal value) {
        return value != null ? value.setScale(SCALE, RoundingMode.HALF_UP) : ZERO_SCALED;
    }
}
