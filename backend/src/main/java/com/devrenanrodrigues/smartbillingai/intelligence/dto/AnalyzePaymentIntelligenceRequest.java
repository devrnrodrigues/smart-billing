package com.devrenanrodrigues.smartbillingai.intelligence.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Locale;

public record AnalyzePaymentIntelligenceRequest(
        OffsetDateTime startDate,
        OffsetDateTime endDate,

        @Size(max = 50, message = "O método de pagamento deve ter no máximo 50 caracteres.")
        String paymentMethod
) {

    public static final long MAX_PERIOD_DAYS = 365L;

    public AnalyzePaymentIntelligenceRequest {
        if (paymentMethod != null) {
            String normalized = paymentMethod.trim().toUpperCase(Locale.ROOT);
            paymentMethod = normalized.isBlank() ? null : normalized;
        }
    }

    public static AnalyzePaymentIntelligenceRequest empty() {
        return new AnalyzePaymentIntelligenceRequest(null, null, null);
    }

    @JsonIgnore
    @AssertTrue(message = "Informe tanto a data inicial quanto a data final do período.")
    public boolean isDatePairConsistent() {
        return (startDate == null && endDate == null) || (startDate != null && endDate != null);
    }

    @JsonIgnore
    @AssertTrue(message = "A data inicial deve ser anterior à data final.")
    public boolean isDateOrderValid() {
        return startDate == null || endDate == null || startDate.isBefore(endDate);
    }

    @JsonIgnore
    @AssertTrue(message = "O período máximo permitido para análise é de 365 dias.")
    public boolean isPeriodWithinMaximumLimit() {
        if (startDate == null || endDate == null || !startDate.isBefore(endDate)) {
            return true;
        }
        return Duration.between(startDate, endDate).compareTo(Duration.ofDays(MAX_PERIOD_DAYS)) <= 0;
    }
}
