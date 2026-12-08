package com.devrenanrodrigues.smartbillingai.intelligence.agent;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentHealthStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class PaymentIntelligenceResponseValidator {

    public static final int MAX_EXECUTIVE_SUMMARY_LENGTH = 1000;
    public static final int MAX_LIST_ITEM_LENGTH = 400;
    public static final int MIN_KEY_FINDINGS = 1;
    public static final int MAX_KEY_FINDINGS = 6;
    public static final int MIN_DETECTED_RISKS = 0;
    public static final int MAX_DETECTED_RISKS = 6;
    public static final int MIN_RECOMMENDATIONS = 1;
    public static final int MAX_RECOMMENDATIONS = 6;

    private static final Set<String> ALLOWED_FIELDS = Set.of(
            "healthStatus",
            "executiveSummary",
            "keyFindings",
            "detectedRisks",
            "recommendations"
    );

    private static final String EMPTY_RESPONSE_MESSAGE = "A resposta da inteligência artificial está vazia.";
    private static final String INVALID_JSON_MESSAGE = "A resposta da inteligência artificial não está em formato JSON válido.";
    private static final String EXTRA_CONTENT_MESSAGE = "A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.";
    private static final String INVALID_HEALTH_STATUS_MESSAGE = "O status de saúde dos pagamentos retornado pela inteligência artificial é inválido.";
    private static final String MISSING_EXECUTIVE_SUMMARY_MESSAGE = "O resumo executivo retornado pela inteligência artificial é obrigatório.";
    private static final String EXECUTIVE_SUMMARY_TOO_LONG_MESSAGE = "O resumo executivo retornado pela inteligência artificial excede o limite de caracteres permitido.";
    private static final String INVALID_KEY_FINDINGS_MESSAGE = "A lista de achados principais retornada pela inteligência artificial é inválida.";
    private static final String INVALID_DETECTED_RISKS_MESSAGE = "A lista de riscos detectados retornada pela inteligência artificial é inválida.";
    private static final String INVALID_RECOMMENDATIONS_MESSAGE = "A lista de recomendações retornada pela inteligência artificial é inválida.";
    private static final String LIST_ITEM_TOO_LONG_MESSAGE = "Um dos itens retornados pela inteligência artificial excede o limite de caracteres permitido.";

    private final ObjectMapper objectMapper;

    public PaymentIntelligenceResponseValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public PaymentIntelligenceAiOutput parseAndValidate(String rawResponse) {
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new AiResponseValidationException(EMPTY_RESPONSE_MESSAGE);
        }

        String trimmed = rawResponse.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw new AiResponseValidationException(EXTRA_CONTENT_MESSAGE);
        }

        JsonNode rootNode = parseStrictJsonObject(trimmed);
        validateOnlyAllowedFields(rootNode);

        PaymentHealthStatus healthStatus = extractHealthStatus(rootNode);
        String executiveSummary = extractRequiredText(
                rootNode,
                "executiveSummary",
                MISSING_EXECUTIVE_SUMMARY_MESSAGE,
                MAX_EXECUTIVE_SUMMARY_LENGTH,
                EXECUTIVE_SUMMARY_TOO_LONG_MESSAGE
        );
        List<String> keyFindings = extractStringList(
                rootNode,
                "keyFindings",
                MIN_KEY_FINDINGS,
                MAX_KEY_FINDINGS,
                INVALID_KEY_FINDINGS_MESSAGE
        );
        List<String> detectedRisks = extractStringList(
                rootNode,
                "detectedRisks",
                MIN_DETECTED_RISKS,
                MAX_DETECTED_RISKS,
                INVALID_DETECTED_RISKS_MESSAGE
        );
        List<String> recommendations = extractStringList(
                rootNode,
                "recommendations",
                MIN_RECOMMENDATIONS,
                MAX_RECOMMENDATIONS,
                INVALID_RECOMMENDATIONS_MESSAGE
        );

        return new PaymentIntelligenceAiOutput(
                healthStatus,
                executiveSummary,
                keyFindings,
                detectedRisks,
                recommendations
        );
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

    private PaymentHealthStatus extractHealthStatus(JsonNode rootNode) {
        JsonNode statusNode = rootNode.get("healthStatus");
        if (statusNode == null || !statusNode.isString() || statusNode.asString().isBlank()) {
            throw new AiResponseValidationException(INVALID_HEALTH_STATUS_MESSAGE);
        }

        try {
            return PaymentHealthStatus.valueOf(statusNode.asString().trim());
        } catch (IllegalArgumentException exception) {
            throw new AiResponseValidationException(INVALID_HEALTH_STATUS_MESSAGE, exception);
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

    private List<String> extractStringList(
            JsonNode rootNode,
            String fieldName,
            int minItems,
            int maxItems,
            String invalidListMessage
    ) {
        JsonNode arrayNode = rootNode.get(fieldName);
        if (arrayNode == null || !arrayNode.isArray()) {
            throw new AiResponseValidationException(invalidListMessage);
        }

        int size = arrayNode.size();
        if (size < minItems || size > maxItems) {
            throw new AiResponseValidationException(invalidListMessage);
        }

        List<String> items = new ArrayList<>(size);
        for (JsonNode element : arrayNode) {
            if (element == null || !element.isString()) {
                throw new AiResponseValidationException(invalidListMessage);
            }
            String value = element.asString().trim();
            if (value.isBlank()) {
                throw new AiResponseValidationException(invalidListMessage);
            }
            if (value.length() > MAX_LIST_ITEM_LENGTH) {
                throw new AiResponseValidationException(LIST_ITEM_TOO_LONG_MESSAGE);
            }
            items.add(value);
        }
        return List.copyOf(items);
    }
}
