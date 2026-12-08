package com.devrenanrodrigues.smartbillingai.support.agent;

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
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerAccountSummary;
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerSupportContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerSupportContextTool;
import com.devrenanrodrigues.smartbillingai.ai.tool.SupportInvoiceEffectiveStatus;
import com.devrenanrodrigues.smartbillingai.ai.tool.SupportInvoiceSnapshot;
import com.devrenanrodrigues.smartbillingai.ai.tool.SupportPaymentSnapshot;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.support.security.AuthenticatedCustomerPrincipal;
import com.devrenanrodrigues.smartbillingai.support.security.UnauthorizedSupportAccessException;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.repository.Repository;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class CustomerSupportAgentTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-08T15:00:00Z");
    private static final String INVOICE_CODE_OVERDUE = "INV-ABCD23456789";
    private static final String INVOICE_CODE_PENDING = "INV-WXYZ98765432";

    @Mock
    private CustomerSupportContextTool customerSupportContextTool;

    @Mock
    private GeminiClient geminiClient;

    private CustomerSupportAgent customerSupportAgent;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        CustomerSupportPromptBuilder promptBuilder = new CustomerSupportPromptBuilder(objectMapper);
        CustomerSupportResponseValidator responseValidator = new CustomerSupportResponseValidator(objectMapper);
        customerSupportAgent = new CustomerSupportAgent(
                customerSupportContextTool,
                promptBuilder,
                geminiClient,
                responseValidator
        );
    }

    @Test
    void shouldAnswerQuestionUsingFinancialContextAndReturnValidatedOutputWithTokens() {
        AuthenticatedCustomerPrincipal principal = buildPrincipal();
        CustomerSupportContext context = buildSupportContext();
        String question = "Por que minha fatura ainda consta em aberto se tentei pagar no cartão?";
        String geminiJson = """
                {
                  "topic": "PAYMENTS",
                  "answer": "A fatura INV-ABCD23456789 permanece vencida com saldo restante de R$ 350,00 porque a tentativa de R$ 350,00 via cartão foi recusada, constando apenas R$ 150,00 aprovados via PIX.",
                  "referencedInvoiceCodes": ["INV-ABCD23456789"]
                }
                """;

        when(customerSupportContextTool.getCustomerSupportContext(principal)).thenReturn(context);
        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class)))
                .thenReturn(new GeminiCompletionResult(geminiJson, "gemini-2.5-flash", 240, 85, 325, 390L));

        AiAgentOutput<CustomerSupportAiOutput> agentOutput = customerSupportAgent.execute(principal, question);

        assertThat(agentOutput.model()).isEqualTo("gemini-2.5-flash");
        assertThat(agentOutput.promptTokens()).isEqualTo(240);
        assertThat(agentOutput.outputTokens()).isEqualTo(85);
        assertThat(agentOutput.totalTokens()).isEqualTo(325);

        CustomerSupportAiOutput output = agentOutput.output();
        assertThat(output.topic()).isEqualTo(SupportTopic.PAYMENTS);
        assertThat(output.answer()).contains(INVOICE_CODE_OVERDUE, "R$ 350,00", "recusada");
        assertThat(output.referencedInvoiceCodes()).containsExactly(INVOICE_CODE_OVERDUE);

        ArgumentCaptor<GeminiPromptRequest> promptCaptor = ArgumentCaptor.forClass(GeminiPromptRequest.class);
        verify(geminiClient).generateStructuredContent(promptCaptor.capture());
        assertThat(promptCaptor.getValue().userPrompt())
                .contains(INVOICE_CODE_OVERDUE)
                .contains(INVOICE_CODE_PENDING)
                .contains(question);
    }

    @Test
    void shouldRejectUnauthenticatedPrincipalOrInvalidQuestionBeforeCallingToolOrGemini() {
        AuthenticatedCustomerPrincipal validPrincipal = buildPrincipal();
        AuthenticatedCustomerPrincipal missingCustomerPrincipal =
                new AuthenticatedCustomerPrincipal(null, FIXED_INSTANT, FIXED_INSTANT.plusSeconds(900));
        String tooLongQuestion = "q".repeat(CustomerSupportPromptBuilder.MAX_QUESTION_LENGTH + 1);

        assertThatThrownBy(() -> customerSupportAgent.answer(null, "Qual meu débito?"))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Identidade autenticada do cliente é obrigatória.");

        assertThatThrownBy(() -> customerSupportAgent.answer(missingCustomerPrincipal, "Qual meu débito?"))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Identidade autenticada do cliente é obrigatória.");

        assertThatThrownBy(() -> customerSupportAgent.answer(validPrincipal, "   "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A pergunta do cliente é obrigatória.");

        assertThatThrownBy(() -> customerSupportAgent.answer(validPrincipal, tooLongQuestion))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A pergunta do cliente excede o limite de caracteres permitido.");

        verifyNoInteractions(customerSupportContextTool, geminiClient);
    }

    @Test
    void shouldPropagateResourceNotFoundExceptionWithoutCallingGemini() {
        AuthenticatedCustomerPrincipal principal = buildPrincipal();
        when(customerSupportContextTool.getCustomerSupportContext(principal))
                .thenThrow(new ResourceNotFoundException("Cliente não encontrado."));

        assertThatThrownBy(() -> customerSupportAgent.answer(principal, "Quais são minhas faturas?"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Cliente não encontrado.");

        verifyNoInteractions(geminiClient);
    }

    @Test
    void shouldPropagateAiExecutionExceptionWhenGeminiProviderFails() {
        AuthenticatedCustomerPrincipal principal = buildPrincipal();
        when(customerSupportContextTool.getCustomerSupportContext(principal)).thenReturn(buildSupportContext());
        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class)))
                .thenThrow(new AiExecutionException(
                        AiErrorType.TIMEOUT,
                        "Tempo limite excedido ao consultar o serviço de inteligência artificial."
                ));

        assertThatThrownBy(() -> customerSupportAgent.answer(principal, "Qual o vencimento das minhas faturas?"))
                .isInstanceOf(AiExecutionException.class)
                .hasMessage("Tempo limite excedido ao consultar o serviço de inteligência artificial.");
    }

    @Test
    void shouldEnrichValidationExceptionWithConsumedTokenMetadataWhenGeminiHallucinatesInvoiceCode() {
        AuthenticatedCustomerPrincipal principal = buildPrincipal();
        String hallucinatedJson = """
                {
                  "topic": "INVOICES",
                  "answer": "Sua fatura INV-FAKE99998888 está paga.",
                  "referencedInvoiceCodes": ["INV-FAKE99998888"]
                }
                """;

        when(customerSupportContextTool.getCustomerSupportContext(principal)).thenReturn(buildSupportContext());
        when(geminiClient.generateStructuredContent(any(GeminiPromptRequest.class)))
                .thenReturn(new GeminiCompletionResult(hallucinatedJson, "gemini-2.5-flash", 180, 40, 220, 250L));

        assertThatThrownBy(() -> customerSupportAgent.execute(principal, "Minhas faturas estão pagas?"))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta da inteligência artificial referencia um código de fatura inexistente no contexto do cliente.")
                .satisfies(exception -> {
                    AiResponseValidationException validationException = (AiResponseValidationException) exception;
                    assertThat(validationException.getModel()).isEqualTo("gemini-2.5-flash");
                    assertThat(validationException.getPromptTokens()).isEqualTo(180);
                    assertThat(validationException.getOutputTokens()).isEqualTo(40);
                    assertThat(validationException.getTotalTokens()).isEqualTo(220);
                });
    }

    @Test
    void shouldNotDependOnRepositoriesNorExposeUuidInOutputRecord() {
        List<Class<?>> agentFieldTypes = Arrays.stream(CustomerSupportAgent.class.getDeclaredFields())
                .<Class<?>>map(Field::getType)
                .toList();

        assertThat(agentFieldTypes).noneMatch(Repository.class::isAssignableFrom);
        assertThat(agentFieldTypes)
                .extracting(Class::getSimpleName)
                .noneMatch(name -> name.endsWith("Repository"));

        List<Class<?>> outputComponentTypes = Arrays.stream(CustomerSupportAiOutput.class.getRecordComponents())
                .<Class<?>>map(RecordComponent::getType)
                .toList();
        assertThat(outputComponentTypes).doesNotContain(UUID.class);
    }

    private AuthenticatedCustomerPrincipal buildPrincipal() {
        return new AuthenticatedCustomerPrincipal(UUID.randomUUID(), FIXED_INSTANT, FIXED_INSTANT.plusSeconds(900));
    }

    private CustomerSupportContext buildSupportContext() {
        OffsetDateTime now = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);
        CustomerAccountSummary summary = new CustomerAccountSummary(
                2L,
                2L,
                1L,
                0L,
                0L,
                new BigDecimal("650.00"),
                new BigDecimal("350.00"),
                false,
                true
        );
        SupportInvoiceSnapshot overdueInvoice = new SupportInvoiceSnapshot(
                INVOICE_CODE_OVERDUE,
                new BigDecimal("500.00"),
                new BigDecimal("150.00"),
                new BigDecimal("350.00"),
                now.minusDays(5),
                SupportInvoiceEffectiveStatus.OVERDUE,
                5L,
                "Mensalidade Dezembro",
                List.of(
                        new SupportPaymentSnapshot(
                                new BigDecimal("350.00"),
                                "CREDIT_CARD",
                                PaymentStatus.DECLINED,
                                now.minusDays(1)
                        ),
                        new SupportPaymentSnapshot(
                                new BigDecimal("150.00"),
                                "PIX",
                                PaymentStatus.APPROVED,
                                now.minusDays(3)
                        )
                ),
                false
        );
        SupportInvoiceSnapshot pendingOnTimeInvoice = new SupportInvoiceSnapshot(
                INVOICE_CODE_PENDING,
                new BigDecimal("300.00"),
                new BigDecimal("0.00"),
                new BigDecimal("300.00"),
                now.plusDays(12),
                SupportInvoiceEffectiveStatus.PENDING_ON_TIME,
                0L,
                "Mensalidade Janeiro",
                List.of(),
                false
        );
        return new CustomerSupportContext(summary, List.of(overdueInvoice, pendingOnTimeInvoice), false, false);
    }
}
