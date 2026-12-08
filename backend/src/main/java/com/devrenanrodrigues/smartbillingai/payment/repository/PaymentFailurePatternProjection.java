package com.devrenanrodrigues.smartbillingai.payment.repository;

public interface PaymentFailurePatternProjection {

    long getInvoicesWithRepeatedDeclinesCount();

    long getDeclinesOnOverdueInvoicesCount();
}
