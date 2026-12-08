package com.devrenanrodrigues.smartbillingai.support.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerAccountSummary;
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerSupportContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.SupportInvoiceEffectiveStatus;
import com.devrenanrodrigues.smartbillingai.ai.tool.SupportInvoiceSnapshot;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.ObjectMapper;

class CustomerSupportResponseValidatorTest {

    private static final String VALID_CODE_ONE = "INV-ABCD23456789";
    private static final String VALID_CODE_TWO = "INV-WXYZ98765432";

    private CustomerSupportResponseValidator validator;
    private CustomerSupportContext context;

    @BeforeEach
    void setUp() {
        validator = new CustomerSupportResponseValidator(new ObjectMapper());
        context = buildContextWithTwoInvoices();
    }

    @Test
    void shouldParseAndValidateValidResponseDeduplicatingReferencedCodes() {
        String validJson = """
                {
                  "topic": "OPEN_DEBTS",
                  "answer": "  Você possui saldo em aberto de R$ 350,00 referente à fatura INV-ABCD23456789.  ",
                  "referencedInvoiceCodes": ["INV-ABCD23456789", "INV-WXYZ98765432", "INV-ABCD23456789"]
                }
                """;

        CustomerSupportAiOutput output = validator.parseAndValidate(validJson, context);

        assertThat(output.topic()).isEqualTo(SupportTopic.OPEN_DEBTS);
        assertThat(output.answer())
                .isEqualTo("Você possui saldo em aberto de R$ 350,00 referente à fatura INV-ABCD23456789.");
        assertThat(output.referencedInvoiceCodes())
                .containsExactly(VALID_CODE_ONE, VALID_CODE_TWO);
    }

    @ParameterizedTest
    @EnumSource(SupportTopic.class)
    void shouldAcceptEveryValidSupportTopic(SupportTopic expectedTopic) {
        String json = """
                {
                  "topic": "%s",
                  "answer": "Atendimento informativo concluído.",
                  "referencedInvoiceCodes": []
                }
                """.formatted(expectedTopic.name());

        CustomerSupportAiOutput output = validator.parseAndValidate(json, context);

        assertThat(output.topic()).isEqualTo(expectedTopic);
        assertThat(output.referencedInvoiceCodes()).isEmpty();
    }

    @Test
    void shouldRejectNullContextAndNullOrBlankResponse() {
        assertThatThrownBy(() -> validator.parseAndValidate("{}", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O contexto de suporte ao cliente é obrigatório.");

        assertThatThrownBy(() -> validator.parseAndValidate(null, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial está vazia.");

        assertThatThrownBy(() -> validator.parseAndValidate("   ", context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial está vazia.");
    }

    @Test
    void shouldRejectMalformedJsonMarkdownWrappersTrailingContentAndExtraFields() {
        String malformed = "{\"topic\":\"INVOICES\",\"answer\":";
        String markdownWrapped = "```json\n{\"topic\":\"INVOICES\",\"answer\":\"Ok\",\"referencedInvoiceCodes\":[]}\n```";
        String trailingObject = "{\"topic\":\"INVOICES\",\"answer\":\"Ok\",\"referencedInvoiceCodes\":[]}{\"x\":1}";
        String extraField = "{\"topic\":\"INVOICES\",\"answer\":\"Ok\",\"referencedInvoiceCodes\":[],\"discount\":10}";

        assertThatThrownBy(() -> validator.parseAndValidate(malformed, context))
                .isInstanceOf(AiResponseValidationException.class);

        assertThatThrownBy(() -> validator.parseAndValidate(markdownWrapped, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");

        assertThatThrownBy(() -> validator.parseAndValidate(trailingObject, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");

        assertThatThrownBy(() -> validator.parseAndValidate(extraField, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");
    }

    @Test
    void shouldRejectInvalidTopicInvalidAnswerAndMalformedReferencedCodes() {
        String invalidTopic = "{\"topic\":\"DISCOUNTS\",\"answer\":\"Ok\",\"referencedInvoiceCodes\":[]}";
        String blankAnswer = "{\"topic\":\"PAYMENTS\",\"answer\":\"   \",\"referencedInvoiceCodes\":[]}";
        String tooLongAnswer = """
                {
                  "topic": "PAYMENTS",
                  "answer": "%s",
                  "referencedInvoiceCodes": []
                }
                """.formatted("a".repeat(CustomerSupportResponseValidator.MAX_ANSWER_LENGTH + 1));
        String nonArrayCodes = "{\"topic\":\"INVOICES\",\"answer\":\"Ok\",\"referencedInvoiceCodes\":\"INV-ABCD23456789\"}";
        String malformedCodeItem = "{\"topic\":\"INVOICES\",\"answer\":\"Ok\",\"referencedInvoiceCodes\":[\"FATURA-1\"]}";

        assertThatThrownBy(() -> validator.parseAndValidate(invalidTopic, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("O tópico de atendimento retornado pela inteligência artificial é inválido.");

        assertThatThrownBy(() -> validator.parseAndValidate(blankAnswer, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta ao cliente retornada pela inteligência artificial é obrigatória.");

        assertThatThrownBy(() -> validator.parseAndValidate(tooLongAnswer, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta ao cliente retornada pela inteligência artificial excede o limite de caracteres permitido.");

        assertThatThrownBy(() -> validator.parseAndValidate(nonArrayCodes, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A lista de códigos de faturas referenciadas retornada pela inteligência artificial é inválida.");

        assertThatThrownBy(() -> validator.parseAndValidate(malformedCodeItem, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A lista de códigos de faturas referenciadas retornada pela inteligência artificial é inválida.");
    }

    @Test
    void shouldRejectHallucinatedInvoiceCodeInReferencedListOrInAnswerProse() {
        String hallucinatedInArray = """
                {
                  "topic": "INVOICES",
                  "answer": "Sua fatura está em aberto.",
                  "referencedInvoiceCodes": ["INV-ZZZZ99998888"]
                }
                """;
        String hallucinatedInProse = """
                {
                  "topic": "DUE_DATES",
                  "answer": "A fatura INV-ZZZZ99998888 vence amanhã.",
                  "referencedInvoiceCodes": []
                }
                """;

        assertThatThrownBy(() -> validator.parseAndValidate(hallucinatedInArray, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial referencia um código de fatura inexistente no contexto do cliente.");

        assertThatThrownBy(() -> validator.parseAndValidate(hallucinatedInProse, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial referencia um código de fatura inexistente no contexto do cliente.");
    }

    @Test
    void shouldRejectAnswerContainingRawUuid() {
        String leakedUuidJson = """
                {
                  "topic": "INVOICES",
                  "answer": "Identificador interno 550e8400-e29b-41d4-a716-446655440000 encontrado.",
                  "referencedInvoiceCodes": []
                }
                """;

        assertThatThrownBy(() -> validator.parseAndValidate(leakedUuidJson, context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém identificadores internos não permitidos.");
    }

    private CustomerSupportContext buildContextWithTwoInvoices() {
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 8, 12, 0, 0, 0, ZoneOffset.UTC);
        CustomerAccountSummary summary = new CustomerAccountSummary(
                2L,
                2L,
                1L,
                0L,
                0L,
                new BigDecimal("650.00"),
                new BigDecimal("350.00"),
                false,
                false
        );
        SupportInvoiceSnapshot first = new SupportInvoiceSnapshot(
                VALID_CODE_ONE,
                new BigDecimal("500.00"),
                new BigDecimal("150.00"),
                new BigDecimal("350.00"),
                now.minusDays(5),
                SupportInvoiceEffectiveStatus.OVERDUE,
                5L,
                "Mensalidade Dezembro",
                List.of(),
                false
        );
        SupportInvoiceSnapshot second = new SupportInvoiceSnapshot(
                VALID_CODE_TWO,
                new BigDecimal("300.00"),
                new BigDecimal("0.00"),
                new BigDecimal("300.00"),
                now.plusDays(10),
                SupportInvoiceEffectiveStatus.PENDING_ON_TIME,
                0L,
                "Mensalidade Janeiro",
                List.of(),
                false
        );
        return new CustomerSupportContext(summary, List.of(first, second), false, false);
    }
}
