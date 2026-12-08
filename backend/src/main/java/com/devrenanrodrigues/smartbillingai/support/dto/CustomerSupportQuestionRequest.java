package com.devrenanrodrigues.smartbillingai.support.dto;

import com.devrenanrodrigues.smartbillingai.support.agent.CustomerSupportPromptBuilder;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CustomerSupportQuestionRequest(
        @NotBlank(message = "A pergunta do cliente é obrigatória.")
        @Size(
                max = CustomerSupportPromptBuilder.MAX_QUESTION_LENGTH,
                message = "A pergunta do cliente excede o limite de caracteres permitido."
        )
        String question
) {
}
