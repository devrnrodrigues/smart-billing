package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.util.List;

public record CustomerSupportContext(
        CustomerAccountSummary accountSummary,
        List<SupportInvoiceSnapshot> invoices,
        boolean invoicesTruncated,
        boolean paymentsTruncated
) {

    public CustomerSupportContext {
        invoices = invoices != null ? List.copyOf(invoices) : List.of();
    }
}
