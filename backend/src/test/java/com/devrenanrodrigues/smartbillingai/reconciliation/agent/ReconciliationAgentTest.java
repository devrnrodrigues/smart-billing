package com.devrenanrodrigues.smartbillingai.reconciliation.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.ai.client.GeminiClient;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiCompletionResult;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiPromptRequest;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentOutput;
import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContext;
import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationStatus;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.repository.Repository;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class ReconciliationAgentTest {

    @Mock
    private GeminiClient geminiClient;

    private ReconciliationAgent agent;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        agent = new ReconciliationAgent(
                new ReconciliationPromptBuilder(objectMapper),
                geminiClient,
                new ReconciliationResponseValidator(objectMapper)
        );
    }

    @Test
    void shouldExecuteReconciliationAnalysisSuccessfully() {
        ReconciliationContext context = buildContext();
        String geminiJson = """
                {
                  "overallStatus": "CRITICAL",
                  "executiveSummary": "Identificadas divergências relevantes entre faturas e pagamentos aprovados.",
                  "keyFindings": ["1 fatura PAID sem pagamento aprovado suficiente."],
                  "recommendedActions": ["Revisar conciliação das faturas divergentes."]
                }
                """;

        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class)))
                .thenReturn(new GeminiCompletionResult(geminiJson, "gemini-2.5-flash", 300, 110, 410, 500L));

        AiAgentOutput<ReconciliationAiOutput> output = agent.execute(context);

        assertThat(output.model()).isEqualTo("gemini-2.5-flash");
        assertThat(output.totalTokens()).isEqualTo(410);
        assertThat(output.output().overallStatus()).isEqualTo(ReconciliationStatus.CRITICAL);
        verify(geminiClient).generateStructuredContent(any(GeminiPromptRequest.class));
    }

    @Test
    void shouldEnrichValidationExceptionWithTokenMetadataOnInvalidPayload() {
        ReconciliationContext context = buildContext();
        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class)))
                .thenReturn(new GeminiCompletionResult("texto invalido", "gemini-2.5-flash", 200, 30, 230, 300L));

        assertThatThrownBy(() -> agent.execute(context))
                .isInstanceOf(AiResponseValidationException.class)
                .satisfies(exception -> {
                    AiResponseValidationException validationException = (AiResponseValidationException) exception;
                    assertThat(validationException.getModel()).isEqualTo("gemini-2.5-flash");
                    assertThat(validationException.getPromptTokens()).isEqualTo(200);
                    assertThat(validationException.getOutputTokens()).isEqualTo(30);
                    assertThat(validationException.getTotalTokens()).isEqualTo(230);
                });
    }

    @Test
    void shouldNotHaveDirectDependencyOnAnyRepository() {
        List<Class<?>> fieldTypes = Arrays.stream(ReconciliationAgent.class.getDeclaredFields())
                .<Class<?>>map(Field::getType)
                .toList();

        assertThat(fieldTypes).noneMatch(Repository.class::isAssignableFrom);
        assertThat(fieldTypes)
                .extracting(Class::getSimpleName)
                .noneMatch(name -> name.endsWith("Repository"));
    }

    private ReconciliationContext buildContext() {
        return new ReconciliationContext(
                OffsetDateTime.of(2026, 12, 8, 16, 0, 0, 0, ZoneOffset.UTC),
                10L,
                9L,
                1L,
                1L,
                1L,
                0L,
                0L,
                0L,
                new BigDecimal("1000.00"),
                new BigDecimal("800.00"),
                false,
                List.of()
        );
    }
}
