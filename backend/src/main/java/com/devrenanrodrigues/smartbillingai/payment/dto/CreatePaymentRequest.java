package com.devrenanrodrigues.smartbillingai.payment.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

public record CreatePaymentRequest(
        @NotNull(message = "A fatura é obrigatória.")
        UUID invoiceId,

        @NotNull(message = "O valor do pagamento é obrigatório.")
        @Positive(message = "O valor do pagamento deve ser maior que zero.")
        @Digits(integer = 17, fraction = 2, message = "O valor do pagamento deve ter no máximo 17 dígitos inteiros e 2 casas decimais.")
        BigDecimal amount,

        @NotBlank(message = "O método de pagamento é obrigatório.")
        @Size(max = 50, message = "O método de pagamento deve ter no máximo 50 caracteres.")
        String paymentMethod
) {
}
