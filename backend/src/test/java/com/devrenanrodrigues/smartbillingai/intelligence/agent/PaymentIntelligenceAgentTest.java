package com.devrenanrodrigues.smartbillingai.intelligence.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.ai.client.GeminiClient;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiCompletionResult;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiPromptRequest;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentOutput;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsTool;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentFailurePatterns;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentPeriodComparison;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendDirection;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendGranularity;
import com.devrenanrodrigues.smartbillingai.ai.tool.SampleConfidenceLevel;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentHealthStatus;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.repository.Repository;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class PaymentIntelligenceAgentTest {

    @Mock
    private GeminiClient geminiClient;

    private PaymentIntelligenceAgent agent;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        PaymentIntelligencePromptBuilder promptBuilder = new PaymentIntelligencePromptBuilder(objectMapper);
        PaymentIntelligenceResponseValidator responseValidator = new PaymentIntelligenceResponseValidator(objectMapper);
        agent = new PaymentIntelligenceAgent(promptBuilder, geminiClient, responseValidator);
    }

    @Test
    void shouldExecuteSuccessfullyAndPreserveModelAndTokenMetadata() {
        PaymentAnalyticsContext context = buildContext();
        String validResponse = """
                {
                  "healthStatus": "ATTENTION",
                  "executiveSummary": "A taxa de aprovação de 75,00% exige atenção nas recusas de cartão.",
                  "keyFindings": [
                    "Foram registradas 12 transações decididas no período."
                  ],
                  "detectedRisks": [
                    "Concentração de recusas em cartão de crédito."
                  ],
                  "recommendations": [
                    "Priorizar ofertas de pagamento via PIX."
                  ]
                }
                """;

        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class)))
                .thenReturn(new GeminiCompletionResult(validResponse, "gemini-2.5-flash", 220, 95, 315, 540L));

        AiAgentOutput<PaymentIntelligenceAiOutput> result = agent.execute(context);

        assertThat(result.model()).isEqualTo("gemini-2.5-flash");
        assertThat(result.promptTokens()).isEqualTo(220);
        assertThat(result.outputTokens()).isEqualTo(95);
        assertThat(result.totalTokens()).isEqualTo(315);
        assertThat(result.output().healthStatus()).isEqualTo(PaymentHealthStatus.ATTENTION);
        assertThat(result.output().keyFindings()).hasSize(1);
        assertThat(result.output().detectedRisks()).hasSize(1);
        assertThat(result.output().recommendations()).hasSize(1);

        ArgumentCaptor<GeminiPromptRequest> requestCaptor = ArgumentCaptor.forClass(GeminiPromptRequest.class);
        verify(geminiClient).generateStructuredContent(requestCaptor.capture());
        assertThat(requestCaptor.getValue().responseSchema()).isNotNull();
    }

    @Test
    void shouldPropagateGeminiProviderErrors() {
        PaymentAnalyticsContext context = buildContext();
        AiExecutionException providerError = new AiExecutionException(
                AiErrorType.TIMEOUT,
                "Tempo limite excedido ao consultar o serviço de inteligência artificial."
        );

        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class))).thenThrow(providerError);

        assertThatThrownBy(() -> agent.execute(context))
                .isSameAs(providerError);
    }

    @Test
    void shouldThrowAiResponseValidationExceptionWithConsumedTokensWhenResponseIsInvalid() {
        PaymentAnalyticsContext context = buildContext();

        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class)))
                .thenReturn(new GeminiCompletionResult(
                        "Texto livre fora do JSON",
                        "gemini-2.5-flash",
                        210,
                        30,
                        240,
                        410L
                ));

        assertThatThrownBy(() -> agent.execute(context))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.")
                .satisfies(throwable -> {
                    AiResponseValidationException validationException = (AiResponseValidationException) throwable;
                    assertThat(validationException.getModel()).isEqualTo("gemini-2.5-flash");
                    assertThat(validationException.getPromptTokens()).isEqualTo(210);
                    assertThat(validationException.getOutputTokens()).isEqualTo(30);
                    assertThat(validationException.getTotalTokens()).isEqualTo(240);
                });
    }

    @Test
    void shouldRejectNullContextWithoutCallingGeminiClient() {
        assertThatThrownBy(() -> agent.execute(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O contexto analítico de pagamentos é obrigatório.");

        verifyNoInteractions(geminiClient);
    }

    @Test
    void shouldNotDependOnAnyRepositoryOrPaymentAnalyticsTool() {
        List<Class<?>> fieldTypes = Arrays.stream(PaymentIntelligenceAgent.class.getDeclaredFields())
                .<Class<?>>map(Field::getType)
                .toList();

        assertThat(fieldTypes).noneMatch(Repository.class::isAssignableFrom);
        assertThat(fieldTypes).doesNotContain(PaymentAnalyticsTool.class);
        assertThat(fieldTypes)
                .extracting(Class::getSimpleName)
                .noneMatch(name -> name.endsWith("Repository"));
    }

    private PaymentAnalyticsContext buildContext() {
        OffsetDateTime start = OffsetDateTime.of(2026, 11, 8, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2026, 12, 8, 0, 0, 0, 0, ZoneOffset.UTC);

        return new PaymentAnalyticsContext(
                start,
                end,
                30L,
                null,
                SampleConfidenceLevel.SUFFICIENT,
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
                PaymentTrendDirection.STABLE,
                List.of(),
                List.of(),
                new PaymentFailurePatterns(1L, 1L, new BigDecimal("33.33"), "CREDIT_CARD", new BigDecimal("50.00")),
                new PaymentPeriodComparison(10L, new BigDecimal("76.00"), new BigDecimal("-1.00"), new BigDecimal("1300.00"), new BigDecimal("3.85"))
        );
    }
}
