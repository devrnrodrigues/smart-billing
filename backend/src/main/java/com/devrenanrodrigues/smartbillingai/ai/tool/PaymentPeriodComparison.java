package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.math.BigDecimal;

public record PaymentPeriodComparison(
        long previousDecidedTransactions,
        BigDecimal previousApprovalRate,
        BigDecimal approvalRateDeltaPp,
        BigDecimal previousApprovedVolume,
        BigDecimal approvedVolumeDeltaPercent
) {
}
