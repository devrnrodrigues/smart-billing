package com.devrenanrodrigues.smartbillingai.recovery.agent;

import com.devrenanrodrigues.smartbillingai.recovery.entity.RiskLevel;

public record RecoveryAiOutput(
        RiskLevel riskLevel,
        String recommendation,
        String generatedMessage
) {
}
