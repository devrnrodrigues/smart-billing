package com.devrenanrodrigues.smartbillingai.ai.client;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
record GeminiApiRequest(
        Content systemInstruction,
        List<Content> contents,
        GenerationConfig generationConfig
) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Content(
            String role,
            List<Part> parts
    ) {
    }

    record Part(String text) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record GenerationConfig(
            Double temperature,
            Integer maxOutputTokens,
            String responseMimeType,
            Map<String, Object> responseSchema
    ) {
    }
}
