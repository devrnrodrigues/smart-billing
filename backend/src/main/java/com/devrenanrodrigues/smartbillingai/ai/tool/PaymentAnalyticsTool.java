package com.devrenanrodrigues.smartbillingai.ai.tool;

import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentFailurePatternProjection;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentMethodAggregate;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentPeriodAggregate;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentTrendAggregateProjection;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Transactional(readOnly = true)
public class PaymentAnalyticsTool {

    private static final Duration DAILY_GRANULARITY_MAX_DURATION = Duration.ofDays(31);

    private final PaymentRepository paymentRepository;
    private final PaymentMetricsCalculator metricsCalculator;

    public PaymentAnalyticsTool(
            PaymentRepository paymentRepository,
            PaymentMetricsCalculator metricsCalculator
    ) {
        this.paymentRepository = paymentRepository;
        this.metricsCalculator = metricsCalculator;
    }

    public PaymentAnalyticsContext getAnalyticsContext(PaymentAnalyticsQuery query) {
        if (query == null) {
            throw new IllegalArgumentException("Os parâmetros da consulta analítica são obrigatórios.");
        }

        OffsetDateTime periodStart = query.periodStart();
        OffsetDateTime periodEnd = query.periodEnd();
        String paymentMethodFilter = query.paymentMethod();

        Duration periodDuration = Duration.between(periodStart, periodEnd);
        long periodDays = Math.max(1L, periodDuration.toDays());
        PaymentTrendGranularity granularity = resolveGranularity(periodDuration);

        OffsetDateTime previousPeriodEnd = periodStart.minus(1L, ChronoUnit.MICROS);
        OffsetDateTime previousPeriodStart = previousPeriodEnd.minus(periodDuration);

        PaymentPeriodAggregate currentAggregate = normalizePeriodAggregate(
                paymentRepository.summarizeByPeriod(periodStart, periodEnd, paymentMethodFilter)
        );
        PaymentPeriodAggregate previousAggregate = normalizePeriodAggregate(
                paymentRepository.summarizeByPeriod(previousPeriodStart, previousPeriodEnd, paymentMethodFilter)
        );
        List<PaymentMethodAggregate> methodAggregates = paymentRepository.summarizeByPaymentMethodAndPeriod(
                periodStart,
                periodEnd,
                paymentMethodFilter
        );
        List<PaymentTrendAggregateProjection> trendProjections = paymentRepository.summarizeTrendByPeriod(
                periodStart,
                periodEnd,
                paymentMethodFilter,
                granularity.sqlUnit()
        );
        PaymentFailurePatternProjection failureProjection = paymentRepository.summarizeFailurePatternsByPeriod(
                periodStart,
                periodEnd,
                paymentMethodFilter
        );

        long decidedTransactions = metricsCalculator.calculateDecidedTransactions(
                currentAggregate.approvedCount(),
                currentAggregate.declinedCount()
        );
        BigDecimal approvalRate = metricsCalculator.calculateApprovalRate(
                currentAggregate.approvedCount(),
                currentAggregate.declinedCount()
        );
        BigDecimal declineRate = metricsCalculator.calculateDeclineRate(
                currentAggregate.approvedCount(),
                currentAggregate.declinedCount()
        );
        BigDecimal refundRate = metricsCalculator.calculateRefundRate(
                currentAggregate.approvedCount(),
                currentAggregate.refundedCount()
        );
        BigDecimal pendingRate = metricsCalculator.calculatePendingRate(
                currentAggregate.pendingCount(),
                currentAggregate.totalTransactions()
        );

        BigDecimal totalAttemptedVolume = metricsCalculator.scaleMoney(currentAggregate.totalAttemptedVolume());
        BigDecimal approvedVolume = metricsCalculator.scaleMoney(currentAggregate.approvedVolume());
        BigDecimal declinedVolume = metricsCalculator.scaleMoney(currentAggregate.declinedVolume());
        BigDecimal pendingVolume = metricsCalculator.scaleMoney(currentAggregate.pendingVolume());
        BigDecimal refundedVolume = metricsCalculator.scaleMoney(currentAggregate.refundedVolume());
        BigDecimal averageTicketApproved = metricsCalculator.calculateAverageTicketApproved(
                approvedVolume,
                currentAggregate.approvedCount()
        );

        List<PaymentMethodMetrics> methodMetrics = buildMethodMetrics(methodAggregates, approvedVolume);
        List<PaymentTrendBucket> trendBuckets = buildTrendBuckets(trendProjections);
        PaymentPeriodComparison periodComparison = buildPeriodComparison(
                decidedTransactions,
                approvalRate,
                approvedVolume,
                previousAggregate
        );
        PaymentFailurePatterns failurePatterns = buildFailurePatterns(
                failureProjection,
                currentAggregate.declinedCount(),
                methodMetrics
        );

        SampleConfidenceLevel sampleConfidence = metricsCalculator.classifySampleConfidence(decidedTransactions);
        PaymentTrendDirection trendDirection = metricsCalculator.classifyTrendDirection(
                decidedTransactions,
                periodComparison.approvalRateDeltaPp(),
                periodComparison.previousDecidedTransactions(),
                trendBuckets
        );

        return new PaymentAnalyticsContext(
                periodStart,
                periodEnd,
                periodDays,
                paymentMethodFilter,
                sampleConfidence,
                currentAggregate.totalTransactions(),
                decidedTransactions,
                currentAggregate.approvedCount(),
                currentAggregate.declinedCount(),
                currentAggregate.pendingCount(),
                currentAggregate.refundedCount(),
                approvalRate,
                declineRate,
                refundRate,
                pendingRate,
                totalAttemptedVolume,
                approvedVolume,
                declinedVolume,
                pendingVolume,
                refundedVolume,
                averageTicketApproved,
                granularity,
                trendDirection,
                methodMetrics,
                trendBuckets,
                failurePatterns,
                periodComparison
        );
    }

    private PaymentTrendGranularity resolveGranularity(Duration periodDuration) {
        return periodDuration.compareTo(DAILY_GRANULARITY_MAX_DURATION) <= 0
                ? PaymentTrendGranularity.DAILY
                : PaymentTrendGranularity.WEEKLY;
    }

    private PaymentPeriodAggregate normalizePeriodAggregate(PaymentPeriodAggregate aggregate) {
        return aggregate != null ? aggregate : PaymentPeriodAggregate.empty();
    }

    private List<PaymentMethodMetrics> buildMethodMetrics(
            List<PaymentMethodAggregate> methodAggregates,
            BigDecimal totalApprovedVolume
    ) {
        if (methodAggregates == null || methodAggregates.isEmpty()) {
            return List.of();
        }
        return methodAggregates.stream()
                .map(aggregate -> {
                    long decided = metricsCalculator.calculateDecidedTransactions(
                            aggregate.approvedCount(),
                            aggregate.declinedCount()
                    );
                    BigDecimal approvedVol = metricsCalculator.scaleMoney(aggregate.approvedVolume());
                    BigDecimal declinedVol = metricsCalculator.scaleMoney(aggregate.declinedVolume());
                    return new PaymentMethodMetrics(
                            aggregate.paymentMethod(),
                            aggregate.totalCount(),
                            decided,
                            aggregate.approvedCount(),
                            aggregate.declinedCount(),
                            aggregate.pendingCount(),
                            aggregate.refundedCount(),
                            metricsCalculator.calculateApprovalRate(aggregate.approvedCount(), aggregate.declinedCount()),
                            metricsCalculator.calculateDeclineRate(aggregate.approvedCount(), aggregate.declinedCount()),
                            metricsCalculator.calculateVolumeSharePercent(approvedVol, totalApprovedVolume),
                            approvedVol,
                            declinedVol
                    );
                })
                .toList();
    }

    private List<PaymentTrendBucket> buildTrendBuckets(List<PaymentTrendAggregateProjection> projections) {
        if (projections == null || projections.isEmpty()) {
            return List.of();
        }
        return projections.stream()
                .map(projection -> {
                    long decided = metricsCalculator.calculateDecidedTransactions(
                            projection.getApprovedCount(),
                            projection.getDeclinedCount()
                    );
                    return new PaymentTrendBucket(
                            projection.getBucketStart().atOffset(ZoneOffset.UTC),
                            projection.getTotalCount(),
                            decided,
                            projection.getApprovedCount(),
                            projection.getDeclinedCount(),
                            projection.getPendingCount(),
                            projection.getRefundedCount(),
                            metricsCalculator.calculateApprovalRate(
                                    projection.getApprovedCount(),
                                    projection.getDeclinedCount()
                            ),
                            metricsCalculator.calculateDeclineRate(
                                    projection.getApprovedCount(),
                                    projection.getDeclinedCount()
                            ),
                            metricsCalculator.scaleMoney(projection.getApprovedVolume()),
                            metricsCalculator.scaleMoney(projection.getDeclinedVolume())
                    );
                })
                .toList();
    }

    private PaymentPeriodComparison buildPeriodComparison(
            long currentDecidedTransactions,
            BigDecimal currentApprovalRate,
            BigDecimal currentApprovedVolume,
            PaymentPeriodAggregate previousAggregate
    ) {
        long previousDecided = metricsCalculator.calculateDecidedTransactions(
                previousAggregate.approvedCount(),
                previousAggregate.declinedCount()
        );
        BigDecimal previousApprovalRate = metricsCalculator.calculateApprovalRate(
                previousAggregate.approvedCount(),
                previousAggregate.declinedCount()
        );
        BigDecimal previousApprovedVolume = metricsCalculator.scaleMoney(previousAggregate.approvedVolume());

        BigDecimal approvalRateDeltaPp = metricsCalculator.calculateApprovalRateDeltaPp(
                currentDecidedTransactions,
                currentApprovalRate,
                previousDecided,
                previousApprovalRate
        );
        BigDecimal approvedVolumeDeltaPercent = metricsCalculator.calculateApprovedVolumeDeltaPercent(
                currentApprovedVolume,
                previousApprovedVolume
        );

        return new PaymentPeriodComparison(
                previousDecided,
                previousApprovalRate,
                approvalRateDeltaPp,
                previousApprovedVolume,
                approvedVolumeDeltaPercent
        );
    }

    private PaymentFailurePatterns buildFailurePatterns(
            PaymentFailurePatternProjection failureProjection,
            long totalDeclinedCount,
            List<PaymentMethodMetrics> methodMetrics
    ) {
        long repeatedDeclines = failureProjection != null
                ? failureProjection.getInvoicesWithRepeatedDeclinesCount()
                : 0L;
        long declinesOnOverdue = failureProjection != null
                ? failureProjection.getDeclinesOnOverdueInvoicesCount()
                : 0L;
        BigDecimal declinesOnOverdueShare = metricsCalculator.calculateDeclinesOnOverdueInvoicesSharePercent(
                declinesOnOverdue,
                totalDeclinedCount
        );

        Optional<PaymentMethodMetrics> highestDeclineMethod = metricsCalculator.findHighestDeclineRateMethod(methodMetrics);
        String methodName = highestDeclineMethod.map(PaymentMethodMetrics::paymentMethod).orElse(null);
        BigDecimal methodDeclineRate = highestDeclineMethod.map(PaymentMethodMetrics::declineRate).orElse(null);

        return new PaymentFailurePatterns(
                repeatedDeclines,
                declinesOnOverdue,
                declinesOnOverdueShare,
                methodName,
                methodDeclineRate
        );
    }
}
