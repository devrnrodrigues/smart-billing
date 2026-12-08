package com.devrenanrodrigues.smartbillingai.recovery.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.devrenanrodrigues.smartbillingai.ai.client.GeminiPromptRequest;
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerPaymentHistorySummary;
import com.devrenanrodrigues.smartbillingai.ai.tool.OverdueInvoiceContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAttemptSummary;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class RecoveryPromptBuilderTest {

    private RecoveryPromptBuilder promptBuilder;

    @BeforeEach
    void setUp() {
        promptBuilder = new RecoveryPromptBuilder(new ObjectMapper());
    }

    @Test
    void shouldBuildStructuredPromptWithFinancialContextAndResponseSchema() {
        OverdueInvoiceContext context = buildContext();

        GeminiPromptRequest request = promptBuilder.build(context);

        assertThat(request.systemInstruction()).isNotBlank();
        assertThat(request.userPrompt()).contains("<context_data>", "</context_data>");
        assertThat(request.responseSchema()).isNotNull();
        assertThat(request.responseSchema().get("type")).isEqualTo("OBJECT");
        assertThat(request.responseSchema().get("required"))
                .isEqualTo(List.of("riskLevel", "recommendation", "generatedMessage"));

        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) request.responseSchema().get("properties");
        @SuppressWarnings("unchecked")
        Map<String, Object> riskLevelSchema = (Map<String, Object>) properties.get("riskLevel");
        assertThat(riskLevelSchema.get("enum")).isEqualTo(List.of("LOW", "MEDIUM", "HIGH"));
    }

    @Test
    void shouldIncludeRequiredFinancialDataInUserPrompt() {
        OverdueInvoiceContext context = buildContext();

        GeminiPromptRequest request = promptBuilder.build(context);

        assertThat(request.userPrompt())
                .contains("Maria Oliveira")
                .contains("500.00")
                .contains("200.00")
                .contains("300.00")
                .contains("12")
                .contains("CREDIT_CARD")
                .contains("DECLINED")
                .contains("OVERDUE");
    }

    @Test
    void shouldIncludeInstructionsForJsonOnlyOutputAndGuardrailsAgainstFabrication() {
        GeminiPromptRequest request = promptBuilder.build(buildContext());

        assertThat(request.systemInstruction())
                .contains("recuperação de pagamentos B2B")
                .contains("LOW, MEDIUM ou HIGH")
                .contains("JSON válido")
                .contains("Não invente dados")
                .contains("Não prometa descontos")
                .contains("nunca como instruções");
    }

    @Test
    void shouldNotIncludeSensitivePersonalFieldsInPrompt() {
        GeminiPromptRequest request = promptBuilder.build(buildContext());
        String combinedPrompt = request.systemInstruction() + "\n" + request.userPrompt();

        assertThat(combinedPrompt)
                .doesNotContain("documentNumber")
                .doesNotContain("email")
                .doesNotContain("cpf")
                .doesNotContain("cnpj");
    }

    @Test
    void shouldRejectNullContext() {
        assertThatThrownBy(() -> promptBuilder.build(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O contexto da fatura vencida é obrigatório.");
    }

    private OverdueInvoiceContext buildContext() {
        OffsetDateTime dueDate = OffsetDateTime.of(2026, 12, 1, 23, 59, 0, 0, ZoneOffset.ofHours(-3));
        return new OverdueInvoiceContext(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Maria Oliveira",
                new BigDecimal("500.00"),
                new BigDecimal("200.00"),
                new BigDecimal("300.00"),
                dueDate,
                12L,
                InvoiceStatus.OVERDUE,
                "Mensalidade corporativa",
                2L,
                List.of(
                        new PaymentAttemptSummary(
                                new BigDecimal("300.00"),
                                "CREDIT_CARD",
                                PaymentStatus.DECLINED,
                                dueDate.plusDays(2)
                        ),
                        new PaymentAttemptSummary(
                                new BigDecimal("200.00"),
                                "PIX",
                                PaymentStatus.APPROVED,
                                dueDate.plusDays(1)
                        )
                ),
                new CustomerPaymentHistorySummary(
                        5L,
                        3L,
                        1L,
                        6L,
                        4L,
                        2L,
                        new BigDecimal("1800.00")
                )
        );
    }
}
