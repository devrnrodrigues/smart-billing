package com.devrenanrodrigues.smartbillingai.invoice.repository;

import java.math.BigDecimal;
import java.util.UUID;

public interface InvoiceReconciliationProjection {

    UUID getInvoiceId();

    UUID getCustomerId();

    String getInvoiceStatus();

    BigDecimal getInvoiceAmount();

    BigDecimal getApprovedPaidAmount();

    long getApprovedPaymentsCount();

    long getPendingPaymentsCount();

    long getDeclinedPaymentsCount();

    long getRefundedPaymentsCount();
}
