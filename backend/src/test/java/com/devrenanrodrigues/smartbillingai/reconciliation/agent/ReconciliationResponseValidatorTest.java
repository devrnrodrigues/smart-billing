package com.devrenanrodrigues.smartbillingai.reconciliation.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.ObjectMapper;

class ReconciliationResponseValidatorTest {

    private ReconciliationResponseValidator validator;

    @BeforeEach
    void setUp() {
        validator = new ReconciliationResponseValidator(new ObjectMapper());
    }

    @Test
    void shouldParseAndValidateValidReconciliationResponse() {
        String validJson = """
                {
                  "overallStatus": "ATTENTION",
                  "executiveSummary": "  Foram detectadas 2 faturas com divergências entre status e pagamentos aprovados.  ",
                  "keyFindings": ["1 fatura PAID sem pagamento aprovado suficiente."],
                  "recommendedActions": ["Auditar os lançamentos de pagamento vinculados."]
                }
                """;

        ReconciliationAiOutput output = validator.parseAndValidate(validJson);

        assertThat(output.overallStatus()).isEqualTo(ReconciliationStatus.ATTENTION);
        assertThat(output.executiveSummary())
                .isEqualTo("Foram detectadas 2 faturas com divergências entre status e pagamentos aprovados.");
        assertThat(output.keyFindings()).containsExactly("1 fatura PAID sem pagamento aprovado suficiente.");
        assertThat(output.recommendedActions()).containsExactly("Auditar os lançamentos de pagamento vinculados.");
    }

    @ParameterizedTest
    @EnumSource(ReconciliationStatus.class)
    void shouldAcceptEveryValidReconciliationStatus(ReconciliationStatus expectedStatus) {
        String json = """
                {
                  "overallStatus": "%s",
                  "executiveSummary": "Resumo executivo de conciliação.",
                  "keyFindings": ["Achado principal."],
                  "recommendedActions": ["Ação recomendada."]
                }
                """.formatted(expectedStatus.name());

        ReconciliationAiOutput output = validator.parseAndValidate(json);

        assertThat(output.overallStatus()).isEqualTo(expectedStatus);
    }

    @Test
    void shouldRejectEmptyInvalidStatusExtraFieldsAndEmptyLists() {
        assertThatThrownBy(() -> validator.parseAndValidate("   "))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial está vazia.");

        String invalidStatus = """
                {
                  "overallStatus": "UNKNOWN",
                  "executiveSummary": "Resumo",
                  "keyFindings": ["Achado"],
                  "recommendedActions": ["Ação"]
                }
                """;
        assertThatThrownBy(() -> validator.parseAndValidate(invalidStatus))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("O status geral de conciliação retornado pela inteligência artificial é inválido.");

        String emptyFindings = """
                {
                  "overallStatus": "RECONCILED",
                  "executiveSummary": "Resumo",
                  "keyFindings": [],
                  "recommendedActions": ["Ação"]
                }
                """;
        assertThatThrownBy(() -> validator.parseAndValidate(emptyFindings))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A lista de achados principais retornada pela inteligência artificial é inválida.");

        String extraField = """
                {
                  "overallStatus": "RECONCILED",
                  "executiveSummary": "Resumo",
                  "keyFindings": ["Achado"],
                  "recommendedActions": ["Ação"],
                  "extra": true
                }
                """;
        assertThatThrownBy(() -> validator.parseAndValidate(extraField))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");
    }
}
