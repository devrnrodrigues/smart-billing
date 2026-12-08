package com.devrenanrodrigues.smartbillingai.payment.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public interface SupportPaymentAttemptProjection {

    UUID getInvoiceId();

    BigDecimal getAmount();

    String getPaymentMethod();

    String getStatus();

    Instant getTransactionDate();
}
