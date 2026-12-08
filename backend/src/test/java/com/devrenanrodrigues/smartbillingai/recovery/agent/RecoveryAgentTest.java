package com.devrenanrodrigues.smartbillingai.recovery.agent;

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
import com.devrenanrodrigues.smartbillingai.ai.tool.BillingContextTool;
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerPaymentHistorySummary;
import com.devrenanrodrigues.smartbillingai.ai.tool.OverdueInvoiceContext;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RiskLevel;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.repository.Repository;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class RecoveryAgentTest {

    @Mock
    private BillingContextTool billingContextTool;

    @Mock
    private GeminiClient geminiClient;

    private RecoveryAgent recoveryAgent;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        RecoveryPromptBuilder promptBuilder = new RecoveryPromptBuilder(objectMapper);
        RecoveryResponseValidator responseValidator = new RecoveryResponseValidator(objectMapper);
        recoveryAgent = new RecoveryAgent(billingContextTool, promptBuilder, geminiClient, responseValidator);
    }

    @Test
    void shouldExecuteFullRecoveryFlowSuccessfullyWithMockedGeminiClient() {
        UUID invoiceId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(invoiceId);
        String validResponse = """
                {
                  "riskLevel": "HIGH",
                  "recommendation": "Realizar contato direto com o financeiro da empresa priorizando regularização via PIX.",
                  "generatedMessage": "Olá Maria Oliveira, identificamos pendência referente à sua fatura vencida. Estamos à disposição para auxiliar na regularização."
                }
                """;

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);
        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class)))
                .thenReturn(new GeminiCompletionResult(validResponse, "gemini-2.5-flash", 120, 75, 195, 420L));

        RecoveryAiOutput output = recoveryAgent.analyze(invoiceId);

        assertThat(output.riskLevel()).isEqualTo(RiskLevel.HIGH);
        assertThat(output.recommendation())
                .isEqualTo("Realizar contato direto com o financeiro da empresa priorizando regularização via PIX.");
        assertThat(output.generatedMessage())
                .contains("Maria Oliveira");
        verify(billingContextTool).getOverdueInvoiceContext(invoiceId);
        verify(geminiClient).generateStructuredContent(any(GeminiPromptRequest.class));
    }

    @Test
    void shouldPropagateResourceNotFoundExceptionWhenInvoiceDoesNotExist() {
        UUID invoiceId = UUID.randomUUID();

        when(billingContextTool.getOverdueInvoiceContext(invoiceId))
                .thenThrow(new ResourceNotFoundException("Fatura não encontrada."));

        assertThatThrownBy(() -> recoveryAgent.analyze(invoiceId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");

        verifyNoInteractions(geminiClient);
    }

    @Test
    void shouldPropagateAiExecutionExceptionWhenGeminiProviderFails() {
        UUID invoiceId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(invoiceId);

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);
        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class)))
                .thenThrow(new AiExecutionException(
                        AiErrorType.PROVIDER_ERROR,
                        "O serviço de inteligência artificial retornou um erro inesperado."
                ));

        assertThatThrownBy(() -> recoveryAgent.analyze(invoiceId))
                .isInstanceOf(AiExecutionException.class)
                .hasMessage("O serviço de inteligência artificial retornou um erro inesperado.");
    }

    @Test
    void shouldThrowAiResponseValidationExceptionWhenGeminiReturnsInvalidPayload() {
        UUID invoiceId = UUID.randomUUID();
        OverdueInvoiceContext context = buildContext(invoiceId);

        when(billingContextTool.getOverdueInvoiceContext(invoiceId)).thenReturn(context);
        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class)))
                .thenReturn(new GeminiCompletionResult(
                        "Resposta fora do padrão JSON",
                        "gemini-2.5-flash",
                        100,
                        20,
                        120,
                        300L
                ));

        assertThatThrownBy(() -> recoveryAgent.analyze(invoiceId))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial contém conteúdo fora da estrutura JSON esperada.");
    }

    @Test
    void shouldNotHaveDirectDependencyOnAnyRepository() {
        List<Class<?>> fieldTypes = Arrays.stream(RecoveryAgent.class.getDeclaredFields())
                .<Class<?>>map(Field::getType)
                .toList();

        assertThat(fieldTypes).noneMatch(Repository.class::isAssignableFrom);
        assertThat(fieldTypes)
                .extracting(Class::getSimpleName)
                .noneMatch(name -> name.endsWith("Repository"));
    }

    private OverdueInvoiceContext buildContext(UUID invoiceId) {
        return new OverdueInvoiceContext(
                invoiceId,
                UUID.randomUUID(),
                "Maria Oliveira",
                new BigDecimal("500.00"),
                new BigDecimal("100.00"),
                new BigDecimal("400.00"),
                OffsetDateTime.now().minusDays(15),
                15L,
                InvoiceStatus.OVERDUE,
                "Mensalidade corporativa",
                2L,
                List.of(),
                new CustomerPaymentHistorySummary(3L, 1L, 1L, 4L, 2L, 2L, new BigDecimal("600.00"))
        );
    }
}
