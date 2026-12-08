package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.math.BigDecimal;

public record CustomerPaymentHistorySummary(
        long totalInvoices,
        long paidInvoices,
        long overdueInvoices,
        long totalPaymentAttempts,
        long approvedPayments,
        long declinedPayments,
        BigDecimal totalApprovedAmount
) {

    public CustomerPaymentHistorySummary {
        if (totalApprovedAmount == null) {
            totalApprovedAmount = BigDecimal.ZERO;
        }
    }
}
