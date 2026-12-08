package com.devrenanrodrigues.smartbillingai.intelligence.dto;

import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentHealthStatus;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentIntelligenceReport;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record PaymentIntelligenceReportResponse(
        UUID id,
        OffsetDateTime periodStart,
        OffsetDateTime periodEnd,
        String paymentMethodFilter,
        long totalTransactions,
        long decidedTransactions,
        BigDecimal approvalRate,
        BigDecimal declineRate,
        BigDecimal approvedVolume,
        PaymentHealthStatus healthStatus,
        String executiveSummary,
        List<String> keyFindings,
        List<String> detectedRisks,
        List<String> recommendations,
        PaymentAnalyticsContext metricsSnapshot,
        OffsetDateTime createdAt
) {

    public PaymentIntelligenceReportResponse {
        keyFindings = keyFindings != null ? List.copyOf(keyFindings) : List.of();
        detectedRisks = detectedRisks != null ? List.copyOf(detectedRisks) : List.of();
        recommendations = recommendations != null ? List.copyOf(recommendations) : List.of();
    }

    public static PaymentIntelligenceReportResponse fromEntity(PaymentIntelligenceReport entity) {
        return new PaymentIntelligenceReportResponse(
                entity.getId(),
                entity.getPeriodStart(),
                entity.getPeriodEnd(),
                entity.getPaymentMethodFilter(),
                entity.getTotalTransactions(),
                entity.getDecidedTransactions(),
                entity.getApprovalRate(),
                entity.getDeclineRate(),
                entity.getApprovedVolume(),
                entity.getHealthStatus(),
                entity.getExecutiveSummary(),
                entity.getKeyFindings(),
                entity.getDetectedRisks(),
                entity.getRecommendations(),
                entity.getMetricsSnapshot(),
                entity.getCreatedAt()
        );
    }
}
