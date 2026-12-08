package com.devrenanrodrigues.smartbillingai.invoice.repository;

import java.math.BigDecimal;

public interface CustomerSupportAccountProjection {

    long getTotalInvoicesCount();

    long getOpenInvoicesCount();

    long getOverdueInvoicesCount();

    long getPaidInvoicesCount();

    long getCancelledInvoicesCount();

    BigDecimal getTotalOpenAmount();

    BigDecimal getTotalOverdueAmount();

    boolean getHasPendingPaymentUnderProcessing();

    boolean getHasRecentDeclinedPayment();
}
