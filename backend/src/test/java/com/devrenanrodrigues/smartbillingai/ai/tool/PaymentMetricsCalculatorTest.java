package com.devrenanrodrigues.smartbillingai.ai.tool;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaymentMetricsCalculatorTest {

    private PaymentMetricsCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new PaymentMetricsCalculator();
    }

    @Test
    void shouldCalculateRatesSeparatingApprovedDeclinedPendingAndRefundedWithoutDistortion() {
        long approved = 8L;
        long declined = 2L;
        long pending = 5L;
        long refunded = 2L;
        long total = approved + declined + pending + refunded;

        assertThat(calculator.calculateDecidedTransactions(approved, declined)).isEqualTo(10L);
        assertThat(calculator.calculateApprovalRate(approved, declined)).isEqualByComparingTo("80.00");
        assertThat(calculator.calculateDeclineRate(approved, declined)).isEqualByComparingTo("20.00");
        assertThat(calculator.calculateRefundRate(approved, refunded)).isEqualByComparingTo("20.00");
        assertThat(calculator.calculatePendingRate(pending, total)).isEqualByComparingTo("29.41");
    }

    @Test
    void shouldHandleRoundingWithBigDecimalHalfUpScaleTwo() {
        assertThat(calculator.calculateApprovalRate(1L, 2L)).isEqualByComparingTo("33.33");
        assertThat(calculator.calculateDeclineRate(1L, 2L)).isEqualByComparingTo("66.67");
        assertThat(calculator.calculateAverageTicketApproved(new BigDecimal("100.00"), 3L))
                .isEqualByComparingTo("33.33");
        assertThat(calculator.calculateVolumeSharePercent(new BigDecimal("200.00"), new BigDecimal("300.00")))
                .isEqualByComparingTo("66.67");
        assertThat(calculator.calculateDeclinesOnOverdueInvoicesSharePercent(2L, 3L))
                .isEqualByComparingTo("66.67");
    }

    @Test
    void shouldPreventDivisionByZeroAcrossAllCalculations() {
        assertThat(calculator.calculateApprovalRate(0L, 0L)).isEqualByComparingTo("0.00");
        assertThat(calculator.calculateDeclineRate(0L, 0L)).isEqualByComparingTo("0.00");
        assertThat(calculator.calculateRefundRate(0L, 0L)).isEqualByComparingTo("0.00");
        assertThat(calculator.calculatePendingRate(0L, 0L)).isEqualByComparingTo("0.00");
        assertThat(calculator.calculateAverageTicketApproved(BigDecimal.ZERO, 0L)).isEqualByComparingTo("0.00");
        assertThat(calculator.calculateVolumeSharePercent(new BigDecimal("50.00"), BigDecimal.ZERO))
                .isEqualByComparingTo("0.00");
        assertThat(calculator.calculateDeclinesOnOverdueInvoicesSharePercent(0L, 0L))
                .isEqualByComparingTo("0.00");
        assertThat(calculator.calculateApprovalRateDeltaPp(0L, BigDecimal.ZERO, 5L, new BigDecimal("80.00")))
                .isNull();
        assertThat(calculator.calculateApprovalRateDeltaPp(5L, new BigDecimal("80.00"), 0L, BigDecimal.ZERO))
                .isNull();
        assertThat(calculator.calculateApprovedVolumeDeltaPercent(new BigDecimal("500.00"), BigDecimal.ZERO))
                .isNull();
    }

    @Test
    void shouldCalculatePeriodComparisonDeltasCorrectly() {
        BigDecimal rateDelta = calculator.calculateApprovalRateDeltaPp(
                10L,
                new BigDecimal("85.00"),
                10L,
                new BigDecimal("78.50")
        );
        BigDecimal volumeDelta = calculator.calculateApprovedVolumeDeltaPercent(
                new BigDecimal("1500.00"),
                new BigDecimal("1200.00")
        );

        assertThat(rateDelta).isEqualByComparingTo("6.50");
        assertThat(volumeDelta).isEqualByComparingTo("25.00");
    }

    @Test
    void shouldClassifySampleConfidenceBasedOnMinimumThreshold() {
        assertThat(calculator.classifySampleConfidence(0L)).isEqualTo(SampleConfidenceLevel.LOW_SAMPLE);
        assertThat(calculator.classifySampleConfidence(4L)).isEqualTo(SampleConfidenceLevel.LOW_SAMPLE);
        assertThat(calculator.classifySampleConfidence(5L)).isEqualTo(SampleConfidenceLevel.SUFFICIENT);
    }

    @Test
    void shouldClassifyTrendDirectionFromPreviousPeriodAndIntraPeriodFallback() {
        assertThat(calculator.classifyTrendDirection(10L, new BigDecimal("3.50"), 10L, List.of()))
                .isEqualTo(PaymentTrendDirection.IMPROVING);
        assertThat(calculator.classifyTrendDirection(10L, new BigDecimal("-2.50"), 10L, List.of()))
                .isEqualTo(PaymentTrendDirection.DEGRADING);
        assertThat(calculator.classifyTrendDirection(10L, new BigDecimal("1.20"), 10L, List.of()))
                .isEqualTo(PaymentTrendDirection.STABLE);
        assertThat(calculator.classifyTrendDirection(3L, new BigDecimal("10.00"), 10L, List.of()))
                .isEqualTo(PaymentTrendDirection.INSUFFICIENT_DATA);

        OffsetDateTime day1 = OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        List<PaymentTrendBucket> degradingBuckets = List.of(
                buildBucket(day1, 4L, 0L),
                buildBucket(day1.plusDays(1), 1L, 3L)
        );
        assertThat(calculator.classifyTrendDirection(8L, null, 0L, degradingBuckets))
                .isEqualTo(PaymentTrendDirection.DEGRADING);
    }

    @Test
    void shouldIdentifyHighestDeclineRateMethodRespectingMinimumDecidedCount() {
        PaymentMethodMetrics lowVolumeMethod = buildMethodMetrics("BOLETO", 1L, 0L, 1L, "100.00");
        PaymentMethodMetrics pixMethod = buildMethodMetrics("PIX", 10L, 9L, 1L, "10.00");
        PaymentMethodMetrics cardMethod = buildMethodMetrics("CREDIT_CARD", 5L, 3L, 2L, "40.00");

        Optional<PaymentMethodMetrics> result = calculator.findHighestDeclineRateMethod(
                List.of(lowVolumeMethod, pixMethod, cardMethod)
        );

        assertThat(result).isPresent();
        assertThat(result.get().paymentMethod()).isEqualTo("CREDIT_CARD");
        assertThat(result.get().declineRate()).isEqualByComparingTo("40.00");

        assertThat(calculator.findHighestDeclineRateMethod(List.of(lowVolumeMethod))).isEmpty();
    }

    private PaymentTrendBucket buildBucket(OffsetDateTime start, long approved, long declined) {
        return new PaymentTrendBucket(
                start,
                approved + declined,
                approved + declined,
                approved,
                declined,
                0L,
                0L,
                calculator.calculateApprovalRate(approved, declined),
                calculator.calculateDeclineRate(approved, declined),
                BigDecimal.ZERO,
                BigDecimal.ZERO
        );
    }

    private PaymentMethodMetrics buildMethodMetrics(
            String method,
            long decided,
            long approved,
            long declined,
            String declineRate
    ) {
        return new PaymentMethodMetrics(
                method,
                decided,
                decided,
                approved,
                declined,
                0L,
                0L,
                new BigDecimal("100.00").subtract(new BigDecimal(declineRate)),
                new BigDecimal(declineRate),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO
        );
    }
}
