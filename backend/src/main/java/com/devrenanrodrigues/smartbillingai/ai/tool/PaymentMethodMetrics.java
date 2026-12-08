package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.math.BigDecimal;

public record PaymentMethodMetrics(
        String paymentMethod,
        long totalCount,
        long decidedCount,
        long approvedCount,
        long declinedCount,
        long pendingCount,
        long refundedCount,
        BigDecimal approvalRate,
        BigDecimal declineRate,
        BigDecimal volumeSharePercent,
        BigDecimal approvedVolume,
        BigDecimal declinedVolume
) {
}
