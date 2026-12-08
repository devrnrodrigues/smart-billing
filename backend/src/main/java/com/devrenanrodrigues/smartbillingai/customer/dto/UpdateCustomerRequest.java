package com.devrenanrodrigues.smartbillingai.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateCustomerRequest(
        @NotBlank(message = "O nome do cliente é obrigatório.")
        @Size(max = 255, message = "O nome do cliente deve ter no máximo 255 caracteres.")
        String name,

        @NotBlank(message = "O e-mail do cliente é obrigatório.")
        @Email(message = "Informe um endereço de e-mail válido.")
        @Size(max = 255, message = "O e-mail do cliente deve ter no máximo 255 caracteres.")
        String email,

        @NotBlank(message = "O número do documento é obrigatório.")
        @Size(max = 50, message = "O número do documento deve ter no máximo 50 caracteres.")
        String documentNumber
) {
}
