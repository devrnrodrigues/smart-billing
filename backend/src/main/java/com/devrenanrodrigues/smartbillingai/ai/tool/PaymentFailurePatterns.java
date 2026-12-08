package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.math.BigDecimal;

public record PaymentFailurePatterns(
        long invoicesWithRepeatedDeclinesCount,
        long declinesOnOverdueInvoicesCount,
        BigDecimal declinesOnOverdueInvoicesSharePercent,
        String highestDeclineRateMethod,
        BigDecimal highestDeclineRate
) {
}
