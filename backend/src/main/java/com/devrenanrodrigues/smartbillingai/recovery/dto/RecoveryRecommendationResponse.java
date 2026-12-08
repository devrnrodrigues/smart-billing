package com.devrenanrodrigues.smartbillingai.recovery.dto;

import com.devrenanrodrigues.smartbillingai.recovery.entity.RecoveryRecommendation;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RiskLevel;
import java.time.OffsetDateTime;
import java.util.UUID;

public record RecoveryRecommendationResponse(
        UUID id,
        UUID invoiceId,
        UUID customerId,
        String customerName,
        RiskLevel riskLevel,
        String recommendation,
        String generatedMessage,
        OffsetDateTime createdAt
) {

    public static RecoveryRecommendationResponse fromEntity(RecoveryRecommendation entity) {
        return new RecoveryRecommendationResponse(
                entity.getId(),
                entity.getInvoice().getId(),
                entity.getInvoice().getCustomer().getId(),
                entity.getInvoice().getCustomer().getName(),
                entity.getRiskLevel(),
                entity.getRecommendation(),
                entity.getGeneratedMessage(),
                entity.getCreatedAt()
        );
    }
}
