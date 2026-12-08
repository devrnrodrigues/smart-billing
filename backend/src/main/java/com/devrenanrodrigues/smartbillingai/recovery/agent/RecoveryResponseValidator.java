package com.devrenanrodrigues.smartbillingai.recovery.agent;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RiskLevel;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class RecoveryResponseValidator {

    public static final int MAX_RECOMMENDATION_LENGTH = 1000;
    public static final int MAX_GENERATED_MESSAGE_LENGTH = 1500;

    private static final Set<String> ALLOWED_FIELDS = Set.of("riskLevel", "recommendation", "generatedMessage");
    private static final String EMPTY_RESPONSE_MESSAGE = "A resposta da inteligência artificial está vazia.";
    private static final String INVALID_JSON_MESSAGE = "A resposta da inteligência artificial não está em formato JSON válido.";
    private static final String EXTRA_CONTENT_MESSAGE = "A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.";
    private static final String INVALID_RISK_LEVEL_MESSAGE = "O nível de risco retornado pela inteligência artificial é inválido.";
    private static final String MISSING_RECOMMENDATION_MESSAGE = "A recomendação retornada pela inteligência artificial é obrigatória.";
    private static final String MISSING_GENERATED_MESSAGE_MESSAGE = "A mensagem de cobrança retornada pela inteligência artificial é obrigatória.";
    private static final String RECOMMENDATION_TOO_LONG_MESSAGE = "A recomendação retornada pela inteligência artificial excede o limite de caracteres permitido.";
    private static final String GENERATED_MESSAGE_TOO_LONG_MESSAGE = "A mensagem de cobrança retornada pela inteligência artificial excede o limite de caracteres permitido.";

    private final ObjectMapper objectMapper;

    public RecoveryResponseValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public RecoveryAiOutput parseAndValidate(String rawResponse) {
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new AiResponseValidationException(EMPTY_RESPONSE_MESSAGE);
        }

        String trimmed = rawResponse.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw new AiResponseValidationException(EXTRA_CONTENT_MESSAGE);
        }

        JsonNode rootNode = parseStrictJsonObject(trimmed);
        validateOnlyAllowedFields(rootNode);

        RiskLevel riskLevel = extractRiskLevel(rootNode);
        String recommendation = extractRequiredText(
                rootNode,
                "recommendation",
                MISSING_RECOMMENDATION_MESSAGE,
                MAX_RECOMMENDATION_LENGTH,
                RECOMMENDATION_TOO_LONG_MESSAGE
        );
        String generatedMessage = extractRequiredText(
                rootNode,
                "generatedMessage",
                MISSING_GENERATED_MESSAGE_MESSAGE,
                MAX_GENERATED_MESSAGE_LENGTH,
                GENERATED_MESSAGE_TOO_LONG_MESSAGE
        );

        return new RecoveryAiOutput(riskLevel, recommendation, generatedMessage);
    }

    private JsonNode parseStrictJsonObject(String json) {
        try (JsonParser parser = objectMapper.createParser(json)) {
            JsonNode node = objectMapper.readTree(parser);
            if (node == null || !node.isObject()) {
                throw new AiResponseValidationException(INVALID_JSON_MESSAGE);
            }
            if (parser.nextToken() != null) {
                throw new AiResponseValidationException(EXTRA_CONTENT_MESSAGE);
            }
            return node;
        } catch (JacksonException exception) {
            if (isTrailingTokenError(exception)) {
                throw new AiResponseValidationException(EXTRA_CONTENT_MESSAGE, exception);
            }
            throw new AiResponseValidationException(INVALID_JSON_MESSAGE, exception);
        }
    }

    private boolean isTrailingTokenError(JacksonException exception) {
        String message = exception.getMessage();
        return message != null && message.contains("Trailing token");
    }

    private void validateOnlyAllowedFields(JsonNode rootNode) {
        for (String fieldName : rootNode.propertyNames()) {
            if (!ALLOWED_FIELDS.contains(fieldName)) {
                throw new AiResponseValidationException(EXTRA_CONTENT_MESSAGE);
            }
        }
    }

    private RiskLevel extractRiskLevel(JsonNode rootNode) {
        JsonNode riskNode = rootNode.get("riskLevel");
        if (riskNode == null || !riskNode.isString() || riskNode.asString().isBlank()) {
            throw new AiResponseValidationException(INVALID_RISK_LEVEL_MESSAGE);
        }

        try {
            return RiskLevel.valueOf(riskNode.asString().trim());
        } catch (IllegalArgumentException exception) {
            throw new AiResponseValidationException(INVALID_RISK_LEVEL_MESSAGE, exception);
        }
    }

    private String extractRequiredText(
            JsonNode rootNode,
            String fieldName,
            String missingMessage,
            int maxLength,
            String tooLongMessage
    ) {
        JsonNode fieldNode = rootNode.get(fieldName);
        if (fieldNode == null || !fieldNode.isString()) {
            throw new AiResponseValidationException(missingMessage);
        }

        String value = fieldNode.asString().trim();
        if (value.isBlank()) {
            throw new AiResponseValidationException(missingMessage);
        }
        if (value.length() > maxLength) {
            throw new AiResponseValidationException(tooLongMessage);
        }
        return value;
    }
}
