package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class PaymentMetricsCalculator {

    public static final int SCALE = 2;
    public static final long DEFAULT_MIN_RELIABLE_SAMPLE = 5L;
    public static final long DEFAULT_MIN_METHOD_DECIDED_COUNT = 3L;
    public static final BigDecimal TREND_STABILITY_THRESHOLD_PP = new BigDecimal("2.00");

    private static final BigDecimal ZERO_SCALED = BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP);
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final BigDecimal NEGATIVE_TREND_THRESHOLD_PP = TREND_STABILITY_THRESHOLD_PP.negate();

    private final long minReliableSample;
    private final long minMethodDecidedCount;

    public PaymentMetricsCalculator() {
        this(DEFAULT_MIN_RELIABLE_SAMPLE, DEFAULT_MIN_METHOD_DECIDED_COUNT);
    }

    PaymentMetricsCalculator(long minReliableSample, long minMethodDecidedCount) {
        this.minReliableSample = minReliableSample;
        this.minMethodDecidedCount = minMethodDecidedCount;
    }

    public long calculateDecidedTransactions(long approvedCount, long declinedCount) {
        return approvedCount + declinedCount;
    }

    public BigDecimal calculateApprovalRate(long approvedCount, long declinedCount) {
        long decided = calculateDecidedTransactions(approvedCount, declinedCount);
        return calculatePercentage(approvedCount, decided);
    }

    public BigDecimal calculateDeclineRate(long approvedCount, long declinedCount) {
        long decided = calculateDecidedTransactions(approvedCount, declinedCount);
        return calculatePercentage(declinedCount, decided);
    }

    public BigDecimal calculateRefundRate(long approvedCount, long refundedCount) {
        return calculatePercentage(refundedCount, approvedCount + refundedCount);
    }

    public BigDecimal calculatePendingRate(long pendingCount, long totalTransactions) {
        return calculatePercentage(pendingCount, totalTransactions);
    }

    public BigDecimal calculateAverageTicketApproved(BigDecimal approvedVolume, long approvedCount) {
        if (approvedCount <= 0L || approvedVolume == null) {
            return ZERO_SCALED;
        }
        return approvedVolume.divide(BigDecimal.valueOf(approvedCount), SCALE, RoundingMode.HALF_UP);
    }

    public BigDecimal calculateVolumeSharePercent(BigDecimal partVolume, BigDecimal totalVolume) {
        if (partVolume == null || totalVolume == null || totalVolume.compareTo(BigDecimal.ZERO) <= 0) {
            return ZERO_SCALED;
        }
        return partVolume.multiply(ONE_HUNDRED).divide(totalVolume, SCALE, RoundingMode.HALF_UP);
    }

    public BigDecimal calculateDeclinesOnOverdueInvoicesSharePercent(
            long declinesOnOverdueInvoicesCount,
            long totalDeclinedCount
    ) {
        return calculatePercentage(declinesOnOverdueInvoicesCount, totalDeclinedCount);
    }

    public BigDecimal calculateApprovalRateDeltaPp(
            long currentDecidedTransactions,
            BigDecimal currentApprovalRate,
            long previousDecidedTransactions,
            BigDecimal previousApprovalRate
    ) {
        if (currentDecidedTransactions <= 0L
                || previousDecidedTransactions <= 0L
                || currentApprovalRate == null
                || previousApprovalRate == null) {
            return null;
        }
        return currentApprovalRate.subtract(previousApprovalRate).setScale(SCALE, RoundingMode.HALF_UP);
    }

    public BigDecimal calculateApprovedVolumeDeltaPercent(
            BigDecimal currentApprovedVolume,
            BigDecimal previousApprovedVolume
    ) {
        if (currentApprovedVolume == null
                || previousApprovedVolume == null
                || previousApprovedVolume.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        return currentApprovedVolume.subtract(previousApprovedVolume)
                .multiply(ONE_HUNDRED)
                .divide(previousApprovedVolume, SCALE, RoundingMode.HALF_UP);
    }

    public SampleConfidenceLevel classifySampleConfidence(long decidedTransactions) {
        return decidedTransactions >= minReliableSample
                ? SampleConfidenceLevel.SUFFICIENT
                : SampleConfidenceLevel.LOW_SAMPLE;
    }

    public PaymentTrendDirection classifyTrendDirection(
            long currentDecidedTransactions,
            BigDecimal approvalRateDeltaPp,
            long previousDecidedTransactions,
            List<PaymentTrendBucket> trendBuckets
    ) {
        if (currentDecidedTransactions < minReliableSample) {
            return PaymentTrendDirection.INSUFFICIENT_DATA;
        }

        if (previousDecidedTransactions >= minReliableSample && approvalRateDeltaPp != null) {
            return classifyFromDelta(approvalRateDeltaPp);
        }

        if (trendBuckets == null || trendBuckets.size() < 2) {
            return PaymentTrendDirection.INSUFFICIENT_DATA;
        }

        int midpoint = trendBuckets.size() / 2;
        long firstHalfApproved = 0L;
        long firstHalfDeclined = 0L;
        for (int i = 0; i < midpoint; i++) {
            firstHalfApproved += trendBuckets.get(i).approvedCount();
            firstHalfDeclined += trendBuckets.get(i).declinedCount();
        }

        long secondHalfApproved = 0L;
        long secondHalfDeclined = 0L;
        for (int i = midpoint; i < trendBuckets.size(); i++) {
            secondHalfApproved += trendBuckets.get(i).approvedCount();
            secondHalfDeclined += trendBuckets.get(i).declinedCount();
        }

        long firstHalfDecided = calculateDecidedTransactions(firstHalfApproved, firstHalfDeclined);
        long secondHalfDecided = calculateDecidedTransactions(secondHalfApproved, secondHalfDeclined);
        if (firstHalfDecided <= 0L || secondHalfDecided <= 0L) {
            return PaymentTrendDirection.INSUFFICIENT_DATA;
        }

        BigDecimal firstHalfRate = calculateApprovalRate(firstHalfApproved, firstHalfDeclined);
        BigDecimal secondHalfRate = calculateApprovalRate(secondHalfApproved, secondHalfDeclined);
        BigDecimal intraPeriodDelta = secondHalfRate.subtract(firstHalfRate).setScale(SCALE, RoundingMode.HALF_UP);
        return classifyFromDelta(intraPeriodDelta);
    }

    public Optional<PaymentMethodMetrics> findHighestDeclineRateMethod(List<PaymentMethodMetrics> methodMetrics) {
        if (methodMetrics == null || methodMetrics.isEmpty()) {
            return Optional.empty();
        }
        return methodMetrics.stream()
                .filter(metrics -> metrics.decidedCount() >= minMethodDecidedCount)
                .filter(metrics -> metrics.declinedCount() > 0L)
                .max(Comparator.comparing(PaymentMethodMetrics::declineRate)
                        .thenComparingLong(PaymentMethodMetrics::declinedCount)
                        .thenComparing(PaymentMethodMetrics::paymentMethod, Comparator.reverseOrder()));
    }

    public BigDecimal scaleMoney(BigDecimal value) {
        return value != null ? value.setScale(SCALE, RoundingMode.HALF_UP) : ZERO_SCALED;
    }

    private BigDecimal calculatePercentage(long numerator, long denominator) {
        if (denominator <= 0L || numerator <= 0L) {
            return ZERO_SCALED;
        }
        return BigDecimal.valueOf(numerator)
                .multiply(ONE_HUNDRED)
                .divide(BigDecimal.valueOf(denominator), SCALE, RoundingMode.HALF_UP);
    }

    private PaymentTrendDirection classifyFromDelta(BigDecimal deltaPp) {
        if (deltaPp.compareTo(TREND_STABILITY_THRESHOLD_PP) >= 0) {
            return PaymentTrendDirection.IMPROVING;
        }
        if (deltaPp.compareTo(NEGATIVE_TREND_THRESHOLD_PP) <= 0) {
            return PaymentTrendDirection.DEGRADING;
        }
        return PaymentTrendDirection.STABLE;
    }
}
