package com.devrenanrodrigues.smartbillingai.payment.repository;

import java.math.BigDecimal;

public record PaymentPeriodAggregate(
        long totalTransactions,
        long approvedCount,
        long declinedCount,
        long pendingCount,
        long refundedCount,
        BigDecimal totalAttemptedVolume,
        BigDecimal approvedVolume,
        BigDecimal declinedVolume,
        BigDecimal pendingVolume,
        BigDecimal refundedVolume
) {

    public PaymentPeriodAggregate {
        totalAttemptedVolume = totalAttemptedVolume != null ? totalAttemptedVolume : BigDecimal.ZERO;
        approvedVolume = approvedVolume != null ? approvedVolume : BigDecimal.ZERO;
        declinedVolume = declinedVolume != null ? declinedVolume : BigDecimal.ZERO;
        pendingVolume = pendingVolume != null ? pendingVolume : BigDecimal.ZERO;
        refundedVolume = refundedVolume != null ? refundedVolume : BigDecimal.ZERO;
    }

    public static PaymentPeriodAggregate empty() {
        return new PaymentPeriodAggregate(
                0L,
                0L,
                0L,
                0L,
                0L,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO
        );
    }
}
