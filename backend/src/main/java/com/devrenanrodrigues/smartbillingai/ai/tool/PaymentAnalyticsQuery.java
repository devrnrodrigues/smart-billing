package com.devrenanrodrigues.smartbillingai.ai.tool;

import java.time.OffsetDateTime;
import java.util.Locale;

public record PaymentAnalyticsQuery(
        OffsetDateTime periodStart,
        OffsetDateTime periodEnd,
        String paymentMethod
) {

    public PaymentAnalyticsQuery {
        if (periodStart == null || periodEnd == null) {
            throw new IllegalArgumentException("As datas inicial e final do período são obrigatórias.");
        }
        if (!periodStart.isBefore(periodEnd)) {
            throw new IllegalArgumentException("A data inicial deve ser anterior à data final.");
        }
        if (paymentMethod != null) {
            String normalized = paymentMethod.trim().toUpperCase(Locale.ROOT);
            paymentMethod = normalized.isBlank() ? null : normalized;
        }
    }
}
