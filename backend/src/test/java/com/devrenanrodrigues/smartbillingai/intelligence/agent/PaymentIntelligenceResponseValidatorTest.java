package com.devrenanrodrigues.smartbillingai.intelligence.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentHealthStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.ObjectMapper;

class PaymentIntelligenceResponseValidatorTest {

    private PaymentIntelligenceResponseValidator validator;

    @BeforeEach
    void setUp() {
        validator = new PaymentIntelligenceResponseValidator(new ObjectMapper());
    }

    @Test
    void shouldParseAndValidateValidJsonResponse() {
        String validJson = """
                {
                  "healthStatus": "ATTENTION",
                  "executiveSummary": "  Taxa de aprovação abaixo da meta devido a recusas em cartão.  ",
                  "keyFindings": [
                    "  PIX atingiu 100% de aprovação no período.  ",
                    "Cartão concentrou todas as recusas."
                  ],
                  "detectedRisks": [
                    "Queda de 10 p.p. na aprovação em relação ao período anterior."
                  ],
                  "recommendations": [
                    "Incentivar pagamento via PIX para clientes com recusas recorrentes."
                  ]
                }
                """;

        PaymentIntelligenceAiOutput output = validator.parseAndValidate(validJson);

        assertThat(output.healthStatus()).isEqualTo(PaymentHealthStatus.ATTENTION);
        assertThat(output.executiveSummary())
                .isEqualTo("Taxa de aprovação abaixo da meta devido a recusas em cartão.");
        assertThat(output.keyFindings()).containsExactly(
                "PIX atingiu 100% de aprovação no período.",
                "Cartão concentrou todas as recusas."
        );
        assertThat(output.detectedRisks()).containsExactly(
                "Queda de 10 p.p. na aprovação em relação ao período anterior."
        );
        assertThat(output.recommendations()).containsExactly(
                "Incentivar pagamento via PIX para clientes com recusas recorrentes."
        );
    }

    @ParameterizedTest
    @EnumSource(PaymentHealthStatus.class)
    void shouldAcceptEveryAllowedHealthStatus(PaymentHealthStatus expectedStatus) {
        String json = """
                {
                  "healthStatus": "%s",
                  "executiveSummary": "Resumo objetivo do período.",
                  "keyFindings": ["Achado principal."],
                  "detectedRisks": [],
                  "recommendations": ["Recomendação prática."]
                }
                """.formatted(expectedStatus.name());

        PaymentIntelligenceAiOutput output = validator.parseAndValidate(json);

        assertThat(output.healthStatus()).isEqualTo(expectedStatus);
        assertThat(output.detectedRisks()).isEmpty();
    }

    @Test
    void shouldRejectNullBlankAndMalformedJson() {
        assertThatThrownBy(() -> validator.parseAndValidate(null))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial está vazia.");

        assertThatThrownBy(() -> validator.parseAndValidate("   "))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial está vazia.");

        assertThatThrownBy(() -> validator.parseAndValidate("{ \"healthStatus\": \"HEALTHY\", "))
                .isInstanceOf(AiResponseValidationException.class);
    }

    @Test
    void shouldRejectExtraPropertiesInsideJson() {
        String withExtraField = """
                {
                  "healthStatus": "HEALTHY",
                  "executiveSummary": "Resumo.",
                  "keyFindings": ["Achado."],
                  "detectedRisks": [],
                  "recommendations": ["Ação."],
                  "unexpectedField": true
                }
                """;

        assertThatThrownBy(() -> validator.parseAndValidate(withExtraField))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");
    }

    @Test
    void shouldRejectMarkdownAndAdditionalTextBeforeOrAfterJson() {
        String baseJson = """
                {"healthStatus":"HEALTHY","executiveSummary":"Resumo.","keyFindings":["Achado."],"detectedRisks":[],"recommendations":["Ação."]}""";

        assertThatThrownBy(() -> validator.parseAndValidate("```json\n" + baseJson + "\n```"))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");

        assertThatThrownBy(() -> validator.parseAndValidate("Segue a análise:\n" + baseJson))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");

        assertThatThrownBy(() -> validator.parseAndValidate(baseJson + "\nFim."))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");

        assertThatThrownBy(() -> validator.parseAndValidate(baseJson + "{\"extra\":1}"))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");
    }

    @Test
    void shouldRejectMissingNullOrInvalidHealthStatusAndExecutiveSummary() {
        String invalidStatus = """
                {"healthStatus":"WARNING","executiveSummary":"Resumo.","keyFindings":["A"],"detectedRisks":[],"recommendations":["R"]}""";
        String nullSummary = """
                {"healthStatus":"HEALTHY","executiveSummary":null,"keyFindings":["A"],"detectedRisks":[],"recommendations":["R"]}""";
        String blankSummary = """
                {"healthStatus":"HEALTHY","executiveSummary":"   ","keyFindings":["A"],"detectedRisks":[],"recommendations":["R"]}""";

        assertThatThrownBy(() -> validator.parseAndValidate(invalidStatus))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("O status de saúde dos pagamentos retornado pela inteligência artificial é inválido.");

        assertThatThrownBy(() -> validator.parseAndValidate(nullSummary))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("O resumo executivo retornado pela inteligência artificial é obrigatório.");

        assertThatThrownBy(() -> validator.parseAndValidate(blankSummary))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("O resumo executivo retornado pela inteligência artificial é obrigatório.");
    }

    @Test
    void shouldEnforceMaximumLengthsForExecutiveSummaryAndListItems() {
        String longSummary = "a".repeat(PaymentIntelligenceResponseValidator.MAX_EXECUTIVE_SUMMARY_LENGTH + 1);
        String longItem = "b".repeat(PaymentIntelligenceResponseValidator.MAX_LIST_ITEM_LENGTH + 1);

        String summaryTooLongJson = """
                {"healthStatus":"HEALTHY","executiveSummary":"%s","keyFindings":["A"],"detectedRisks":[],"recommendations":["R"]}"""
                .formatted(longSummary);

        String itemTooLongJson = """
                {"healthStatus":"HEALTHY","executiveSummary":"Resumo.","keyFindings":["%s"],"detectedRisks":[],"recommendations":["R"]}"""
                .formatted(longItem);

        assertThatThrownBy(() -> validator.parseAndValidate(summaryTooLongJson))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("O resumo executivo retornado pela inteligência artificial excede o limite de caracteres permitido.");

        assertThatThrownBy(() -> validator.parseAndValidate(itemTooLongJson))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("Um dos itens retornados pela inteligência artificial excede o limite de caracteres permitido.");
    }

    @Test
    void shouldEnforceMinimumAndMaximumListSizesAndNonEmptyItems() {
        String emptyFindings = """
                {"healthStatus":"HEALTHY","executiveSummary":"Resumo.","keyFindings":[],"detectedRisks":[],"recommendations":["R"]}""";
        String sevenFindings = """
                {"healthStatus":"HEALTHY","executiveSummary":"Resumo.","keyFindings":["1","2","3","4","5","6","7"],"detectedRisks":[],"recommendations":["R"]}""";
        String sevenRisks = """
                {"healthStatus":"CRITICAL","executiveSummary":"Resumo.","keyFindings":["1"],"detectedRisks":["1","2","3","4","5","6","7"],"recommendations":["R"]}""";
        String emptyRecommendations = """
                {"healthStatus":"HEALTHY","executiveSummary":"Resumo.","keyFindings":["1"],"detectedRisks":[],"recommendations":[]}""";
        String blankItem = """
                {"healthStatus":"HEALTHY","executiveSummary":"Resumo.","keyFindings":["   "],"detectedRisks":[],"recommendations":["R"]}""";
        String nullRisks = """
                {"healthStatus":"HEALTHY","executiveSummary":"Resumo.","keyFindings":["1"],"detectedRisks":null,"recommendations":["R"]}""";

        assertThatThrownBy(() -> validator.parseAndValidate(emptyFindings))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A lista de achados principais retornada pela inteligência artificial é inválida.");

        assertThatThrownBy(() -> validator.parseAndValidate(sevenFindings))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A lista de achados principais retornada pela inteligência artificial é inválida.");

        assertThatThrownBy(() -> validator.parseAndValidate(sevenRisks))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A lista de riscos detectados retornada pela inteligência artificial é inválida.");

        assertThatThrownBy(() -> validator.parseAndValidate(emptyRecommendations))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A lista de recomendações retornada pela inteligência artificial é inválida.");

        assertThatThrownBy(() -> validator.parseAndValidate(blankItem))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A lista de achados principais retornada pela inteligência artificial é inválida.");

        assertThatThrownBy(() -> validator.parseAndValidate(nullRisks))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A lista de riscos detectados retornada pela inteligência artificial é inválida.");
    }
}
