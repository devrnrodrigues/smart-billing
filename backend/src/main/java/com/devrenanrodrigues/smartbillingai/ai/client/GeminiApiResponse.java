package com.devrenanrodrigues.smartbillingai.ai.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@JsonIgnoreProperties(ignoreUnknown = true)
record GeminiApiResponse(
        List<Candidate> candidates,
        UsageMetadata usageMetadata,
        String modelVersion
) {

    String extractText() {
        if (candidates == null || candidates.isEmpty()) {
            return "";
        }
        Candidate firstCandidate = candidates.get(0);
        if (firstCandidate == null || firstCandidate.content() == null || firstCandidate.content().parts() == null) {
            return "";
        }
        return firstCandidate.content().parts().stream()
                .filter(Objects::nonNull)
                .map(Part::text)
                .filter(Objects::nonNull)
                .collect(Collectors.joining())
                .trim();
    }

    int promptTokens() {
        return usageMetadata != null && usageMetadata.promptTokenCount() != null
                ? usageMetadata.promptTokenCount()
                : 0;
    }

    int outputTokens() {
        return usageMetadata != null && usageMetadata.candidatesTokenCount() != null
                ? usageMetadata.candidatesTokenCount()
                : 0;
    }

    int totalTokens() {
        return usageMetadata != null && usageMetadata.totalTokenCount() != null
                ? usageMetadata.totalTokenCount()
                : 0;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Candidate(
            Content content,
            String finishReason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Content(List<Part> parts) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Part(String text) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record UsageMetadata(
            Integer promptTokenCount,
            Integer candidatesTokenCount,
            Integer totalTokenCount
    ) {
    }
}
