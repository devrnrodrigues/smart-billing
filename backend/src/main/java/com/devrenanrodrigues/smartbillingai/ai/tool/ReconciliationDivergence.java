package com.devrenanrodrigues.smartbillingai.ai.tool;

import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import java.math.BigDecimal;
import java.util.UUID;

public record ReconciliationDivergence(
        UUID invoiceId,
        UUID customerId,
        InvoiceStatus invoiceStatus,
        BigDecimal invoiceAmount,
        BigDecimal approvedPaidAmount,
        BigDecimal differenceAmount,
        long approvedPaymentsCount,
        long pendingPaymentsCount,
        long declinedPaymentsCount,
        long refundedPaymentsCount,
        ReconciliationDivergenceType divergenceType,
        String description
) {
}
