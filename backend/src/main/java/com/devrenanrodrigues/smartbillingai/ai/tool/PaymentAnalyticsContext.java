package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record PaymentAnalyticsContext(
        OffsetDateTime periodStart,
        OffsetDateTime periodEnd,
        long periodDays,
        String appliedPaymentMethodFilter,
        SampleConfidenceLevel sampleConfidence,
        long totalTransactions,
        long decidedTransactions,
        long approvedCount,
        long declinedCount,
        long pendingCount,
        long refundedCount,
        BigDecimal approvalRate,
        BigDecimal declineRate,
        BigDecimal refundRate,
        BigDecimal pendingRate,
        BigDecimal totalAttemptedVolume,
        BigDecimal approvedVolume,
        BigDecimal declinedVolume,
        BigDecimal pendingVolume,
        BigDecimal refundedVolume,
        BigDecimal averageTicketApproved,
        PaymentTrendGranularity trendGranularity,
        PaymentTrendDirection trendDirection,
        List<PaymentMethodMetrics> methodMetrics,
        List<PaymentTrendBucket> trendBuckets,
        PaymentFailurePatterns failurePatterns,
        PaymentPeriodComparison periodComparison
) {

    public PaymentAnalyticsContext {
        methodMetrics = methodMetrics != null ? List.copyOf(methodMetrics) : List.of();
        trendBuckets = trendBuckets != null ? List.copyOf(trendBuckets) : List.of();
    }
}
