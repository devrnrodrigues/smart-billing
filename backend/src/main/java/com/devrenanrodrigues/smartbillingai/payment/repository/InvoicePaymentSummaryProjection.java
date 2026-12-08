package com.devrenanrodrigues.smartbillingai.payment.repository;

import java.math.BigDecimal;
import java.util.UUID;

public interface InvoicePaymentSummaryProjection {

    UUID getInvoiceId();

    long getTotalAttemptsCount();

    BigDecimal getApprovedAmount();
}
