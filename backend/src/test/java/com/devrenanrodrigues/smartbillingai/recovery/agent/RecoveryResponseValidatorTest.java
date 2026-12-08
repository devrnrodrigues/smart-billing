package com.devrenanrodrigues.smartbillingai.recovery.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RiskLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.ObjectMapper;

class RecoveryResponseValidatorTest {

    private RecoveryResponseValidator validator;

    @BeforeEach
    void setUp() {
        validator = new RecoveryResponseValidator(new ObjectMapper());
    }

    @Test
    void shouldParseAndValidateValidJsonResponse() {
        String validJson = """
                {
                  "riskLevel": "MEDIUM",
                  "recommendation": "  Enviar lembrete estruturado por canal corporativo com resumo do saldo pendente.  ",
                  "generatedMessage": "  Olá Maria, identificamos um saldo em aberto na sua fatura vencida.  "
                }
                """;

        RecoveryAiOutput output = validator.parseAndValidate(validJson);

        assertThat(output.riskLevel()).isEqualTo(RiskLevel.MEDIUM);
        assertThat(output.recommendation())
                .isEqualTo("Enviar lembrete estruturado por canal corporativo com resumo do saldo pendente.");
        assertThat(output.generatedMessage())
                .isEqualTo("Olá Maria, identificamos um saldo em aberto na sua fatura vencida.");
    }

    @ParameterizedTest
    @EnumSource(RiskLevel.class)
    void shouldAcceptEveryValidRiskLevel(RiskLevel expectedRiskLevel) {
        String validJson = """
                {
                  "riskLevel": "%s",
                  "recommendation": "Estratégia objetiva de cobrança.",
                  "generatedMessage": "Mensagem personalizada de cobrança."
                }
                """.formatted(expectedRiskLevel.name());

        RecoveryAiOutput output = validator.parseAndValidate(validJson);

        assertThat(output.riskLevel()).isEqualTo(expectedRiskLevel);
    }

    @Test
    void shouldRejectNullAndBlankRawResponse() {
        assertThatThrownBy(() -> validator.parseAndValidate(null))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial está vazia.");

        assertThatThrownBy(() -> validator.parseAndValidate("   "))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial está vazia.");
    }

    @Test
    void shouldRejectMalformedJson() {
        String malformedJson = "{ \"riskLevel\": \"HIGH\", \"recommendation\": ";

        assertThatThrownBy(() -> validator.parseAndValidate(malformedJson))
                .isInstanceOf(AiResponseValidationException.class);
    }

    @Test
    void shouldRejectMissingRequiredFields() {
        String missingRisk = "{\"recommendation\":\"Contato\",\"generatedMessage\":\"Olá\"}";
        String missingRecommendation = "{\"riskLevel\":\"LOW\",\"generatedMessage\":\"Olá\"}";
        String missingMessage = "{\"riskLevel\":\"LOW\",\"recommendation\":\"Contato\"}";

        assertThatThrownBy(() -> validator.parseAndValidate(missingRisk))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("O nível de risco retornado pela inteligência artificial é inválido.");

        assertThatThrownBy(() -> validator.parseAndValidate(missingRecommendation))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A recomendação retornada pela inteligência artificial é obrigatória.");

        assertThatThrownBy(() -> validator.parseAndValidate(missingMessage))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A mensagem de cobrança retornada pela inteligência artificial é obrigatória.");
    }

    @Test
    void shouldRejectEmptyFields() {
        String blankRecommendation = "{\"riskLevel\":\"LOW\",\"recommendation\":\"   \",\"generatedMessage\":\"Olá\"}";
        String blankMessage = "{\"riskLevel\":\"LOW\",\"recommendation\":\"Contato\",\"generatedMessage\":\"   \"}";

        assertThatThrownBy(() -> validator.parseAndValidate(blankRecommendation))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A recomendação retornada pela inteligência artificial é obrigatória.");

        assertThatThrownBy(() -> validator.parseAndValidate(blankMessage))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A mensagem de cobrança retornada pela inteligência artificial é obrigatória.");
    }

    @Test
    void shouldRejectInvalidRiskLevel() {
        String invalidRisk = "{\"riskLevel\":\"CRITICAL\",\"recommendation\":\"Contato\",\"generatedMessage\":\"Olá\"}";

        assertThatThrownBy(() -> validator.parseAndValidate(invalidRisk))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("O nível de risco retornado pela inteligência artificial é inválido.");
    }

    @Test
    void shouldRejectAdditionalTextBeforeOrAfterJson() {
        String textBefore = "Aqui está o JSON:\n{\"riskLevel\":\"LOW\",\"recommendation\":\"Contato\",\"generatedMessage\":\"Olá\"}";
        String textAfter = "{\"riskLevel\":\"LOW\",\"recommendation\":\"Contato\",\"generatedMessage\":\"Olá\"}\nObrigado!";
        String markdownWrapped = "```json\n{\"riskLevel\":\"LOW\",\"recommendation\":\"Contato\",\"generatedMessage\":\"Olá\"}\n```";
        String twoObjects = "{\"riskLevel\":\"LOW\",\"recommendation\":\"Contato\",\"generatedMessage\":\"Olá\"}{\"extra\":true}";

        assertThatThrownBy(() -> validator.parseAndValidate(textBefore))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");

        assertThatThrownBy(() -> validator.parseAndValidate(textAfter))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");

        assertThatThrownBy(() -> validator.parseAndValidate(markdownWrapped))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");

        assertThatThrownBy(() -> validator.parseAndValidate(twoObjects))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");
    }

    @Test
    void shouldRejectUnexpectedExtraFieldsInJsonObject() {
        String withExtraField = """
                {
                  "riskLevel": "HIGH",
                  "recommendation": "Contato imediato",
                  "generatedMessage": "Olá, fatura em aberto.",
                  "invoiceStatus": "PAID"
                }
                """;

        assertThatThrownBy(() -> validator.parseAndValidate(withExtraField))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");
    }

    @Test
    void shouldRejectFieldsExceedingMaximumAllowedLength() {
        String longRecommendation = "a".repeat(RecoveryResponseValidator.MAX_RECOMMENDATION_LENGTH + 1);
        String longMessage = "b".repeat(RecoveryResponseValidator.MAX_GENERATED_MESSAGE_LENGTH + 1);

        String tooLongRecommendationJson = """
                {
                  "riskLevel": "MEDIUM",
                  "recommendation": "%s",
                  "generatedMessage": "Mensagem válida."
                }
                """.formatted(longRecommendation);

        String tooLongMessageJson = """
                {
                  "riskLevel": "MEDIUM",
                  "recommendation": "Recomendação válida.",
                  "generatedMessage": "%s"
                }
                """.formatted(longMessage);

        assertThatThrownBy(() -> validator.parseAndValidate(tooLongRecommendationJson))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A recomendação retornada pela inteligência artificial excede o limite de caracteres permitido.");

        assertThatThrownBy(() -> validator.parseAndValidate(tooLongMessageJson))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A mensagem de cobrança retornada pela inteligência artificial excede o limite de caracteres permitido.");
    }
}
