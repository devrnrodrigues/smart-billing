package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record PaymentTrendBucket(
        OffsetDateTime bucketStart,
        long totalCount,
        long decidedCount,
        long approvedCount,
        long declinedCount,
        long pendingCount,
        long refundedCount,
        BigDecimal approvalRate,
        BigDecimal declineRate,
        BigDecimal approvedVolume,
        BigDecimal declinedVolume
) {
}
