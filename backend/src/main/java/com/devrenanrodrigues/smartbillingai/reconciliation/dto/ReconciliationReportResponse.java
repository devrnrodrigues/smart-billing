package com.devrenanrodrigues.smartbillingai.reconciliation.dto;

import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContext;
import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationReport;
import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record ReconciliationReportResponse(
        UUID id,
        long totalInvoices,
        long reconciledInvoices,
        long divergentInvoices,
        long totalDivergences,
        BigDecimal totalBilledAmount,
        BigDecimal totalApprovedPaidAmount,
        ReconciliationStatus overallStatus,
        String executiveSummary,
        List<String> keyFindings,
        List<String> recommendedActions,
        ReconciliationContext reconciliationSnapshot,
        OffsetDateTime createdAt
) {

    public ReconciliationReportResponse {
        keyFindings = keyFindings != null ? List.copyOf(keyFindings) : List.of();
        recommendedActions = recommendedActions != null ? List.copyOf(recommendedActions) : List.of();
    }

    public static ReconciliationReportResponse fromEntity(ReconciliationReport entity) {
        return new ReconciliationReportResponse(
                entity.getId(),
                entity.getTotalInvoices(),
                entity.getReconciledInvoices(),
                entity.getDivergentInvoices(),
                entity.getTotalDivergences(),
                entity.getTotalBilledAmount(),
                entity.getTotalApprovedPaidAmount(),
                entity.getOverallStatus(),
                entity.getExecutiveSummary(),
                entity.getKeyFindings(),
                entity.getRecommendedActions(),
                entity.getReconciliationSnapshot(),
                entity.getCreatedAt()
        );
    }
}
