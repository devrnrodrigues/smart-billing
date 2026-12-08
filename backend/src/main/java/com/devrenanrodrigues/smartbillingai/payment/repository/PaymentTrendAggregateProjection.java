package com.devrenanrodrigues.smartbillingai.payment.repository;

import java.math.BigDecimal;
import java.time.Instant;

public interface PaymentTrendAggregateProjection {

    Instant getBucketStart();

    long getTotalCount();

    long getApprovedCount();

    long getDeclinedCount();

    long getPendingCount();

    long getRefundedCount();

    BigDecimal getApprovedVolume();

    BigDecimal getDeclinedVolume();
}
