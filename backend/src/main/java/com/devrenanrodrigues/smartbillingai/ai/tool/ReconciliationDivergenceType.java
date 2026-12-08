package com.devrenanrodrigues.smartbillingai.ai.tool;

public enum ReconciliationDivergenceType {
    PAID_WITHOUT_SUFFICIENT_APPROVED_PAYMENTS,
    OVERPAID_INVOICE,
    CANCELLED_WITH_APPROVED_PAYMENTS,
    OPEN_INVOICE_FULLY_PAID
}
