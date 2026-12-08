package com.devrenanrodrigues.smartbillingai.ai.client;

import java.util.Map;

public record GeminiPromptRequest(
        String systemInstruction,
        String userPrompt,
        Map<String, Object> responseSchema
) {

    public GeminiPromptRequest {
        if (userPrompt == null || userPrompt.isBlank()) {
            throw new IllegalArgumentException("O prompt do usuário é obrigatório.");
        }
    }
}
