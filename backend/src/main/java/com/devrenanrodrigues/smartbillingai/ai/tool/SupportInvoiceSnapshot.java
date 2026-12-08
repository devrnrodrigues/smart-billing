package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record SupportInvoiceSnapshot(
        String invoiceCode,
        BigDecimal originalAmount,
        BigDecimal approvedPaidAmount,
        BigDecimal remainingBalance,
        OffsetDateTime dueDate,
        SupportInvoiceEffectiveStatus effectiveStatus,
        long daysOverdue,
        String description,
        List<SupportPaymentSnapshot> paymentAttempts,
        boolean hasMorePaymentAttempts
) {

    public SupportInvoiceSnapshot {
        paymentAttempts = paymentAttempts != null ? List.copyOf(paymentAttempts) : List.of();
    }
}
