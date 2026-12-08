package com.devrenanrodrigues.smartbillingai.payment.repository;

import java.math.BigDecimal;

public record PaymentMethodAggregate(
        String paymentMethod,
        long totalCount,
        long approvedCount,
        long declinedCount,
        long pendingCount,
        long refundedCount,
        BigDecimal approvedVolume,
        BigDecimal declinedVolume,
        BigDecimal totalVolume
) {

    public PaymentMethodAggregate {
        approvedVolume = approvedVolume != null ? approvedVolume : BigDecimal.ZERO;
        declinedVolume = declinedVolume != null ? declinedVolume : BigDecimal.ZERO;
        totalVolume = totalVolume != null ? totalVolume : BigDecimal.ZERO;
    }
}
