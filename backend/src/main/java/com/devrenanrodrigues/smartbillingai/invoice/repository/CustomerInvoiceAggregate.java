package com.devrenanrodrigues.smartbillingai.invoice.repository;

public record CustomerInvoiceAggregate(
        long totalInvoices,
        long paidInvoices,
        long overdueInvoices
) {
}
