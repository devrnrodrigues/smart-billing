package com.devrenanrodrigues.smartbillingai.reconciliation.agent;

import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationStatus;
import java.util.List;

public record ReconciliationAiOutput(
        ReconciliationStatus overallStatus,
        String executiveSummary,
        List<String> keyFindings,
        List<String> recommendedActions
) {

    public ReconciliationAiOutput {
        keyFindings = keyFindings != null ? List.copyOf(keyFindings) : List.of();
        recommendedActions = recommendedActions != null ? List.copyOf(recommendedActions) : List.of();
    }
}
