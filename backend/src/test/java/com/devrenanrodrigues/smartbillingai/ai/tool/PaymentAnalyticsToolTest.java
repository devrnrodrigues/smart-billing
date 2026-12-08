package com.devrenanrodrigues.smartbillingai.ai.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentFailurePatternProjection;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentMethodAggregate;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentPeriodAggregate;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentTrendAggregateProjection;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class PaymentAnalyticsToolTest {

    @Mock
    private PaymentRepository paymentRepository;

    private PaymentAnalyticsTool analyticsTool;

    @BeforeEach
    void setUp() {
        analyticsTool = new PaymentAnalyticsTool(paymentRepository, new PaymentMetricsCalculator());
    }

    @Test
    void shouldAssembleDailyAnalyticsContextForPeriodUpTo31Days() {
        OffsetDateTime start = OffsetDateTime.of(2026, 11, 10, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2026, 12, 10, 0, 0, 0, 0, ZoneOffset.UTC);
        PaymentAnalyticsQuery query = new PaymentAnalyticsQuery(start, end, "   ");

        PaymentPeriodAggregate current = new PaymentPeriodAggregate(
                13L,
                7L,
                3L,
                2L,
                1L,
                new BigDecimal("1800.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("450.00"),
                new BigDecimal("250.00"),
                new BigDecimal("100.00")
        );
        PaymentPeriodAggregate previous = new PaymentPeriodAggregate(
                10L,
                8L,
                2L,
                0L,
                0L,
                new BigDecimal("1000.00"),
                new BigDecimal("800.00"),
                new BigDecimal("200.00"),
                BigDecimal.ZERO,
                BigDecimal.ZERO
        );
        List<PaymentMethodAggregate> methods = List.of(
                new PaymentMethodAggregate(
                        "PIX",
                        6L,
                        5L,
                        0L,
                        1L,
                        0L,
                        new BigDecimal("700.00"),
                        BigDecimal.ZERO,
                        new BigDecimal("850.00")
                ),
                new PaymentMethodAggregate(
                        "CREDIT_CARD",
                        7L,
                        2L,
                        3L,
                        1L,
                        1L,
                        new BigDecimal("300.00"),
                        new BigDecimal("450.00"),
                        new BigDecimal("950.00")
                )
        );
        PaymentTrendAggregateProjection bucket = mockTrendProjection(
                Instant.parse("2026-12-01T00:00:00Z"),
                10L,
                7L,
                3L,
                new BigDecimal("1000.00"),
                new BigDecimal("450.00")
        );
        PaymentFailurePatternProjection failureProjection = mockFailureProjection(2L, 2L);

        when(paymentRepository.summarizeByPeriod(eq(start), eq(end), eq(null))).thenReturn(current);
        when(paymentRepository.summarizeByPeriod(any(), eq(start.minusNanos(1000L)), eq(null))).thenReturn(previous);
        when(paymentRepository.summarizeByPaymentMethodAndPeriod(start, end, null)).thenReturn(methods);
        when(paymentRepository.summarizeTrendByPeriod(start, end, null, "day")).thenReturn(List.of(bucket));
        when(paymentRepository.summarizeFailurePatternsByPeriod(start, end, null)).thenReturn(failureProjection);

        PaymentAnalyticsContext context = analyticsTool.getAnalyticsContext(query);

        assertThat(context.periodDays()).isEqualTo(30L);
        assertThat(context.appliedPaymentMethodFilter()).isNull();
        assertThat(context.sampleConfidence()).isEqualTo(SampleConfidenceLevel.SUFFICIENT);
        assertThat(context.totalTransactions()).isEqualTo(13L);
        assertThat(context.decidedTransactions()).isEqualTo(10L);
        assertThat(context.approvalRate()).isEqualByComparingTo("70.00");
        assertThat(context.declineRate()).isEqualByComparingTo("30.00");
        assertThat(context.refundRate()).isEqualByComparingTo("12.50");
        assertThat(context.pendingRate()).isEqualByComparingTo("15.38");
        assertThat(context.averageTicketApproved()).isEqualByComparingTo("142.86");
        assertThat(context.trendGranularity()).isEqualTo(PaymentTrendGranularity.DAILY);
        assertThat(context.trendDirection()).isEqualTo(PaymentTrendDirection.DEGRADING);
        assertThat(context.methodMetrics()).hasSize(2);
        assertThat(context.methodMetrics().get(0).volumeSharePercent()).isEqualByComparingTo("70.00");
        assertThat(context.failurePatterns().invoicesWithRepeatedDeclinesCount()).isEqualTo(2L);
        assertThat(context.failurePatterns().declinesOnOverdueInvoicesSharePercent()).isEqualByComparingTo("66.67");
        assertThat(context.failurePatterns().highestDeclineRateMethod()).isEqualTo("CREDIT_CARD");
        assertThat(context.failurePatterns().highestDeclineRate()).isEqualByComparingTo("60.00");
        assertThat(context.periodComparison().approvalRateDeltaPp()).isEqualByComparingTo("-10.00");
        assertThat(context.periodComparison().approvedVolumeDeltaPercent()).isEqualByComparingTo("25.00");
    }

    @Test
    void shouldUseWeeklyGranularityAndNormalizedPaymentMethodForPeriodOver31Days() {
        OffsetDateTime start = OffsetDateTime.of(2026, 10, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        PaymentAnalyticsQuery query = new PaymentAnalyticsQuery(start, end, "  pix  ");

        when(paymentRepository.summarizeByPeriod(any(), any(), eq("PIX"))).thenReturn(PaymentPeriodAggregate.empty());
        when(paymentRepository.summarizeByPaymentMethodAndPeriod(start, end, "PIX")).thenReturn(List.of());
        when(paymentRepository.summarizeTrendByPeriod(start, end, "PIX", "week")).thenReturn(List.of());
        when(paymentRepository.summarizeFailurePatternsByPeriod(start, end, "PIX")).thenReturn(null);

        PaymentAnalyticsContext context = analyticsTool.getAnalyticsContext(query);

        assertThat(context.appliedPaymentMethodFilter()).isEqualTo("PIX");
        assertThat(context.trendGranularity()).isEqualTo(PaymentTrendGranularity.WEEKLY);
        assertThat(context.sampleConfidence()).isEqualTo(SampleConfidenceLevel.LOW_SAMPLE);
        assertThat(context.trendDirection()).isEqualTo(PaymentTrendDirection.INSUFFICIENT_DATA);
        verify(paymentRepository).summarizeTrendByPeriod(start, end, "PIX", "week");
    }

    @Test
    void shouldRejectInvalidQueries() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        assertThatThrownBy(() -> analyticsTool.getAnalyticsContext(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Os parâmetros da consulta analítica são obrigatórios.");

        assertThatThrownBy(() -> new PaymentAnalyticsQuery(now, now, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A data inicial deve ser anterior à data final.");

        assertThatThrownBy(() -> new PaymentAnalyticsQuery(null, now, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("As datas inicial e final do período são obrigatórias.");
    }

    @Test
    void shouldEnforceReadOnlyTransactionAndContainNoPersonalDataFields() {
        Transactional transactional = PaymentAnalyticsTool.class.getAnnotation(Transactional.class);
        assertThat(transactional).isNotNull();
        assertThat(transactional.readOnly()).isTrue();

        List<Class<?>> contextTypes = List.of(
                PaymentAnalyticsContext.class,
                PaymentMethodMetrics.class,
                PaymentTrendBucket.class,
                PaymentFailurePatterns.class,
                PaymentPeriodComparison.class
        );

        for (Class<?> recordType : contextTypes) {
            List<String> componentNames = Arrays.stream(recordType.getRecordComponents())
                    .map(RecordComponent::getName)
                    .toList();
            assertThat(componentNames).doesNotContain(
                    "customerId",
                    "customerName",
                    "name",
                    "email",
                    "documentNumber",
                    "cpf",
                    "cnpj",
                    "invoiceId",
                    "paymentId"
            );
        }
    }

    private PaymentTrendAggregateProjection mockTrendProjection(
            Instant bucketStart,
            long total,
            long approved,
            long declined,
            BigDecimal approvedVolume,
            BigDecimal declinedVolume
    ) {
        PaymentTrendAggregateProjection projection = mock(PaymentTrendAggregateProjection.class);
        when(projection.getBucketStart()).thenReturn(bucketStart);
        when(projection.getTotalCount()).thenReturn(total);
        when(projection.getApprovedCount()).thenReturn(approved);
        when(projection.getDeclinedCount()).thenReturn(declined);
        when(projection.getPendingCount()).thenReturn(0L);
        when(projection.getRefundedCount()).thenReturn(0L);
        when(projection.getApprovedVolume()).thenReturn(approvedVolume);
        when(projection.getDeclinedVolume()).thenReturn(declinedVolume);
        return projection;
    }

    private PaymentFailurePatternProjection mockFailureProjection(long repeatedDeclines, long declinesOnOverdue) {
        PaymentFailurePatternProjection projection = mock(PaymentFailurePatternProjection.class);
        when(projection.getInvoicesWithRepeatedDeclinesCount()).thenReturn(repeatedDeclines);
        when(projection.getDeclinesOnOverdueInvoicesCount()).thenReturn(declinesOnOverdue);
        return projection;
    }
}
