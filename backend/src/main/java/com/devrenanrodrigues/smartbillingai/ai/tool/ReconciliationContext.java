package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record ReconciliationContext(
        OffsetDateTime generatedAt,
        long totalInvoices,
        long reconciledInvoices,
        long divergentInvoices,
        long totalDivergences,
        long paidWithoutSufficientPaymentCount,
        long overpaidInvoiceCount,
        long cancelledWithApprovedPaymentCount,
        long openInvoiceFullyPaidCount,
        BigDecimal totalBilledAmount,
        BigDecimal totalApprovedPaidAmount,
        boolean divergencesTruncated,
        List<ReconciliationDivergence> divergences
) {

    public ReconciliationContext {
        divergences = divergences != null ? List.copyOf(divergences) : List.of();
    }
}
