package com.devrenanrodrigues.smartbillingai.invoice.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record CreateInvoiceRequest(
        @NotNull(message = "O cliente é obrigatório.")
        UUID customerId,

        @NotNull(message = "O valor da fatura é obrigatório.")
        @Positive(message = "O valor da fatura deve ser maior que zero.")
        @Digits(integer = 17, fraction = 2, message = "O valor da fatura deve ter no máximo 17 dígitos inteiros e 2 casas decimais.")
        BigDecimal amount,

        @NotNull(message = "A data de vencimento é obrigatória.")
        OffsetDateTime dueDate,

        @Size(max = 1000, message = "A descrição da fatura deve ter no máximo 1000 caracteres.")
        String description
) {
}
