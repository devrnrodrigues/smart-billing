package com.devrenanrodrigues.smartbillingai.ai.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai.gemini")
public record GeminiProperties(
        String apiKey,
        String baseUrl,
        String model,
        Duration connectTimeout,
        Duration readTimeout,
        Double temperature,
        Integer maxOutputTokens
) {

    public GeminiProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://generativelanguage.googleapis.com";
        }
        if (model == null || model.isBlank()) {
            model = "gemini-2.5-flash";
        }
        if (connectTimeout == null) {
            connectTimeout = Duration.ofSeconds(5);
        }
        if (readTimeout == null) {
            readTimeout = Duration.ofSeconds(20);
        }
        if (temperature == null) {
            temperature = 0.2;
        }
        if (maxOutputTokens == null) {
            maxOutputTokens = 1024;
        }
    }
}
