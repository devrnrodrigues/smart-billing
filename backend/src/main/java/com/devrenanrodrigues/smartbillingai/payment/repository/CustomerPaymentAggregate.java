package com.devrenanrodrigues.smartbillingai.payment.repository;

import java.math.BigDecimal;

public record CustomerPaymentAggregate(
        long totalAttempts,
        long approvedPayments,
        long declinedPayments,
        BigDecimal totalApprovedAmount
) {

    public CustomerPaymentAggregate {
        if (totalApprovedAmount == null) {
            totalApprovedAmount = BigDecimal.ZERO;
        }
    }
}
