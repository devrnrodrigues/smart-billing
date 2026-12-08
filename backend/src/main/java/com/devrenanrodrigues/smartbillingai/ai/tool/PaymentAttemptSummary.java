package com.devrenanrodrigues.smartbillingai.ai.tool;

import com.devrenanrodrigues.smartbillingai.payment.entity.Payment;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record PaymentAttemptSummary(
        BigDecimal amount,
        String paymentMethod,
        PaymentStatus status,
        OffsetDateTime transactionDate
) {

    public static PaymentAttemptSummary fromEntity(Payment payment) {
        return new PaymentAttemptSummary(
                payment.getAmount(),
                payment.getPaymentMethod(),
                payment.getStatus(),
                payment.getTransactionDate()
        );
    }
}
