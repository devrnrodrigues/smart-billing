package com.devrenanrodrigues.smartbillingai.ai.tool;

import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record OverdueInvoiceContext(
        UUID invoiceId,
        UUID customerId,
        String customerName,
        BigDecimal invoiceAmount,
        BigDecimal approvedAmount,
        BigDecimal remainingBalance,
        OffsetDateTime dueDate,
        long daysOverdue,
        InvoiceStatus invoiceStatus,
        String description,
        long declinedAttemptsCount,
        List<PaymentAttemptSummary> paymentAttempts,
        CustomerPaymentHistorySummary customerPaymentHistory
) {

    public OverdueInvoiceContext {
        paymentAttempts = paymentAttempts != null ? List.copyOf(paymentAttempts) : List.of();
    }
}
