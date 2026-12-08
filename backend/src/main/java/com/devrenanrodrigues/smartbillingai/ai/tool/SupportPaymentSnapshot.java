package com.devrenanrodrigues.smartbillingai.ai.tool;

import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record SupportPaymentSnapshot(
        BigDecimal amount,
        String paymentMethod,
        PaymentStatus status,
        OffsetDateTime transactionDate
) {
}
