package com.devrenanrodrigues.smartbillingai.support.agent;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerSupportContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.SupportInvoiceSnapshot;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class CustomerSupportResponseValidator {

    public static final int MAX_ANSWER_LENGTH = 2000;

    private static final Set<String> ALLOWED_FIELDS = Set.of("topic", "answer", "referencedInvoiceCodes");
    private static final Pattern PUBLIC_CODE_PATTERN =
            Pattern.compile("^INV-[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{12}$");
    private static final Pattern INVOICE_CODE_TOKEN_PATTERN =
            Pattern.compile("(?i)\\bINV-[A-Z0-9-]+\\b");
    private static final Pattern UUID_PATTERN =
            Pattern.compile("(?i)\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b");

    private static final String REQUIRED_CONTEXT_MESSAGE = "O contexto de suporte ao cliente é obrigatório.";
    private static final String EMPTY_RESPONSE_MESSAGE = "A resposta da inteligência artificial está vazia.";
    private static final String INVALID_JSON_MESSAGE =
            "A resposta da inteligência artificial não está em formato JSON válido.";
    private static final String EXTRA_CONTENT_MESSAGE =
            "A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.";
    private static final String INVALID_TOPIC_MESSAGE =
            "O tópico de atendimento retornado pela inteligência artificial é inválido.";
    private static final String MISSING_ANSWER_MESSAGE =
            "A resposta ao cliente retornada pela inteligência artificial é obrigatória.";
    private static final String ANSWER_TOO_LONG_MESSAGE =
            "A resposta ao cliente retornada pela inteligência artificial excede o limite de caracteres permitido.";
    private static final String INVALID_REFERENCED_CODES_MESSAGE =
            "A lista de códigos de faturas referenciadas retornada pela inteligência artificial é inválida.";
    private static final String UNKNOWN_INVOICE_CODE_MESSAGE =
            "A resposta da inteligência artificial referencia um código de fatura inexistente no contexto do cliente.";
    private static final String FORBIDDEN_IDENTIFIER_IN_ANSWER_MESSAGE =
            "A resposta da inteligência artificial contém identificadores internos não permitidos.";

    private final ObjectMapper objectMapper;

    public CustomerSupportResponseValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public CustomerSupportAiOutput parseAndValidate(String rawResponse, CustomerSupportContext context) {
        if (context == null) {
            throw new IllegalArgumentException(REQUIRED_CONTEXT_MESSAGE);
        }
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new AiResponseValidationException(EMPTY_RESPONSE_MESSAGE);
        }

        String trimmed = rawResponse.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw new AiResponseValidationException(EXTRA_CONTENT_MESSAGE);
        }

        JsonNode rootNode = parseStrictJsonObject(trimmed);
        validateOnlyAllowedFields(rootNode);

        SupportTopic topic = extractTopic(rootNode);
        String answer = extractAnswer(rootNode);

        Set<String> allowedInvoiceCodes = context.invoices().stream()
                .map(SupportInvoiceSnapshot::invoiceCode)
                .filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet());

        List<String> referencedInvoiceCodes = extractReferencedInvoiceCodes(rootNode, allowedInvoiceCodes);
        validateAnswerGrounding(answer, allowedInvoiceCodes);

        return new CustomerSupportAiOutput(topic, answer, referencedInvoiceCodes);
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

    private SupportTopic extractTopic(JsonNode rootNode) {
        JsonNode topicNode = rootNode.get("topic");
        if (topicNode == null || !topicNode.isString() || topicNode.asString().isBlank()) {
            throw new AiResponseValidationException(INVALID_TOPIC_MESSAGE);
        }

        try {
            return SupportTopic.valueOf(topicNode.asString().trim());
        } catch (IllegalArgumentException exception) {
            throw new AiResponseValidationException(INVALID_TOPIC_MESSAGE, exception);
        }
    }

    private String extractAnswer(JsonNode rootNode) {
        JsonNode answerNode = rootNode.get("answer");
        if (answerNode == null || !answerNode.isString()) {
            throw new AiResponseValidationException(MISSING_ANSWER_MESSAGE);
        }

        String value = answerNode.asString().trim();
        if (value.isBlank()) {
            throw new AiResponseValidationException(MISSING_ANSWER_MESSAGE);
        }
        if (value.length() > MAX_ANSWER_LENGTH) {
            throw new AiResponseValidationException(ANSWER_TOO_LONG_MESSAGE);
        }
        return value;
    }

    private List<String> extractReferencedInvoiceCodes(JsonNode rootNode, Set<String> allowedInvoiceCodes) {
        JsonNode codesNode = rootNode.get("referencedInvoiceCodes");
        if (codesNode == null || !codesNode.isArray()) {
            throw new AiResponseValidationException(INVALID_REFERENCED_CODES_MESSAGE);
        }

        Set<String> uniqueCodes = new LinkedHashSet<>();
        for (JsonNode itemNode : codesNode) {
            if (itemNode == null || !itemNode.isString()) {
                throw new AiResponseValidationException(INVALID_REFERENCED_CODES_MESSAGE);
            }

            String code = itemNode.asString().trim();
            if (code.isBlank() || !INVOICE_CODE_TOKEN_PATTERN.matcher(code).matches()) {
                throw new AiResponseValidationException(INVALID_REFERENCED_CODES_MESSAGE);
            }
            if (!allowedInvoiceCodes.contains(code) || !PUBLIC_CODE_PATTERN.matcher(code).matches()) {
                throw new AiResponseValidationException(UNKNOWN_INVOICE_CODE_MESSAGE);
            }
            uniqueCodes.add(code);
        }

        return List.copyOf(uniqueCodes);
    }

    private void validateAnswerGrounding(String answer, Set<String> allowedInvoiceCodes) {
        if (UUID_PATTERN.matcher(answer).find()) {
            throw new AiResponseValidationException(FORBIDDEN_IDENTIFIER_IN_ANSWER_MESSAGE);
        }

        Matcher codeMatcher = INVOICE_CODE_TOKEN_PATTERN.matcher(answer);
        while (codeMatcher.find()) {
            String mentionedCode = codeMatcher.group();
            if (!allowedInvoiceCodes.contains(mentionedCode) || !PUBLIC_CODE_PATTERN.matcher(mentionedCode).matches()) {
                throw new AiResponseValidationException(UNKNOWN_INVOICE_CODE_MESSAGE);
            }
        }
    }
}
