package com.devrenanrodrigues.smartbillingai.payment.dto;

import jakarta.validation.constraints.NotNull;

public record SimulatePaymentRequest(
        @NotNull(message = "O resultado da simulação é obrigatório.")
        PaymentSimulationResult result
) {
}
