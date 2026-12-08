package com.devrenanrodrigues.smartbillingai.support.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CreateSupportSessionRequest(
        @NotNull(message = "O identificador do cliente é obrigatório.")
        UUID customerId
) {
}
