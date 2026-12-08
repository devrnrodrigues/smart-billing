package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.math.BigDecimal;

public record CustomerAccountSummary(
        long totalInvoicesCount,
        long openInvoicesCount,
        long overdueInvoicesCount,
        long paidInvoicesCount,
        long cancelledInvoicesCount,
        BigDecimal totalOpenAmount,
        BigDecimal totalOverdueAmount,
        boolean hasPendingPaymentUnderProcessing,
        boolean hasRecentDeclinedPayment
) {
}
