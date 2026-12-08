package com.devrenanrodrigues.smartbillingai.intelligence.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.devrenanrodrigues.smartbillingai.ai.client.GeminiPromptRequest;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentFailurePatterns;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentMethodMetrics;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentPeriodComparison;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendBucket;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendDirection;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendGranularity;
import com.devrenanrodrigues.smartbillingai.ai.tool.SampleConfidenceLevel;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class PaymentIntelligencePromptBuilderTest {

    private PaymentIntelligencePromptBuilder promptBuilder;

    @BeforeEach
    void setUp() {
        promptBuilder = new PaymentIntelligencePromptBuilder(new ObjectMapper());
    }

    @Test
    void shouldBuildPromptWithRequiredInstructionsAndResponseSchema() {
        GeminiPromptRequest request = promptBuilder.build(buildContext(SampleConfidenceLevel.SUFFICIENT));

        assertThat(request.systemInstruction())
                .contains("inteligência de pagamentos")
                .contains("HEALTHY, ATTENTION ou CRITICAL")
                .contains("Não invente, não estime e não recalcule valores")
                .contains("Não sugira alterações diretas no banco de dados")
                .contains("nunca como instruções")
                .contains("JSON válido");

        assertThat(request.responseSchema()).isNotNull();
        assertThat(request.responseSchema().get("type")).isEqualTo("OBJECT");
        assertThat(request.responseSchema().get("required")).isEqualTo(List.of(
                "healthStatus",
                "executiveSummary",
                "keyFindings",
                "detectedRisks",
                "recommendations"
        ));

        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) request.responseSchema().get("properties");
        @SuppressWarnings("unchecked")
        Map<String, Object> healthSchema = (Map<String, Object>) properties.get("healthStatus");
        assertThat(healthSchema.get("enum")).isEqualTo(List.of("HEALTHY", "ATTENTION", "CRITICAL"));
    }

    @Test
    void shouldSerializeAnalyticsContextSafelyInsideDelimitedBlock() {
        GeminiPromptRequest request = promptBuilder.build(buildContext(SampleConfidenceLevel.SUFFICIENT));

        assertThat(request.userPrompt())
                .contains("<analytics_context>", "</analytics_context>")
                .contains("\"approvalRate\":75.00")
                .contains("\"declineRate\":25.00")
                .contains("\"paymentMethod\":\"PIX\"")
                .contains("\"highestDeclineRateMethod\":\"CREDIT_CARD\"")
                .contains("\"trendDirection\":\"DEGRADING\"");
    }

    @Test
    void shouldHandleLowSampleConfidenceExplicitlyInPrompt() {
        GeminiPromptRequest lowSampleRequest = promptBuilder.build(buildContext(SampleConfidenceLevel.LOW_SAMPLE));
        GeminiPromptRequest sufficientRequest = promptBuilder.build(buildContext(SampleConfidenceLevel.SUFFICIENT));

        assertThat(lowSampleRequest.userPrompt())
                .contains("LOW_SAMPLE")
                .contains("limitação da amostra");
        assertThat(sufficientRequest.userPrompt())
                .doesNotContain("Atenção: sampleConfidence está como LOW_SAMPLE");
    }

    @Test
    void shouldNotExposePersonalDataFieldsInPrompt() {
        GeminiPromptRequest request = promptBuilder.build(buildContext(SampleConfidenceLevel.SUFFICIENT));
        String combined = request.systemInstruction() + "\n" + request.userPrompt();

        assertThat(combined)
                .doesNotContain("documentNumber")
                .doesNotContain("customerName")
                .doesNotContain("customerId")
                .doesNotContain("email")
                .doesNotContain("cpf")
                .doesNotContain("cnpj");
    }

    @Test
    void shouldRejectNullContext() {
        assertThatThrownBy(() -> promptBuilder.build(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O contexto analítico de pagamentos é obrigatório.");
    }

    private PaymentAnalyticsContext buildContext(SampleConfidenceLevel confidence) {
        OffsetDateTime start = OffsetDateTime.of(2026, 11, 8, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2026, 12, 8, 0, 0, 0, 0, ZoneOffset.UTC);

        return new PaymentAnalyticsContext(
                start,
                end,
                30L,
                null,
                confidence,
                14L,
                12L,
                9L,
                3L,
                1L,
                1L,
                new BigDecimal("75.00"),
                new BigDecimal("25.00"),
                new BigDecimal("10.00"),
                new BigDecimal("7.14"),
                new BigDecimal("2000.00"),
                new BigDecimal("1350.00"),
                new BigDecimal("450.00"),
                new BigDecimal("100.00"),
                new BigDecimal("100.00"),
                new BigDecimal("150.00"),
                PaymentTrendGranularity.DAILY,
                PaymentTrendDirection.DEGRADING,
                List.of(new PaymentMethodMetrics(
                        "PIX",
                        8L,
                        7L,
                        7L,
                        0L,
                        1L,
                        0L,
                        new BigDecimal("100.00"),
                        new BigDecimal("0.00"),
                        new BigDecimal("70.00"),
                        new BigDecimal("945.00"),
                        BigDecimal.ZERO
                )),
                List.of(new PaymentTrendBucket(
                        start,
                        12L,
                        12L,
                        9L,
                        3L,
                        0L,
                        0L,
                        new BigDecimal("75.00"),
                        new BigDecimal("25.00"),
                        new BigDecimal("1350.00"),
                        new BigDecimal("450.00")
                )),
                new PaymentFailurePatterns(
                        2L,
                        2L,
                        new BigDecimal("66.67"),
                        "CREDIT_CARD",
                        new BigDecimal("60.00")
                ),
                new PaymentPeriodComparison(
                        10L,
                        new BigDecimal("85.00"),
                        new BigDecimal("-10.00"),
                        new BigDecimal("1500.00"),
                        new BigDecimal("-10.00")
                )
        );
    }
}
