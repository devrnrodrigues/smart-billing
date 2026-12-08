package com.devrenanrodrigues.smartbillingai.intelligence.agent;

import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentHealthStatus;
import java.util.List;

public record PaymentIntelligenceAiOutput(
        PaymentHealthStatus healthStatus,
        String executiveSummary,
        List<String> keyFindings,
        List<String> detectedRisks,
        List<String> recommendations
) {

    public PaymentIntelligenceAiOutput {
        keyFindings = keyFindings != null ? List.copyOf(keyFindings) : List.of();
        detectedRisks = detectedRisks != null ? List.copyOf(detectedRisks) : List.of();
        recommendations = recommendations != null ? List.copyOf(recommendations) : List.of();
    }
}
