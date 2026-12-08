package com.devrenanrodrigues.smartbillingai.support.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.support.agent.CustomerSupportPromptBuilder;
import com.devrenanrodrigues.smartbillingai.support.agent.SupportTopic;
import com.devrenanrodrigues.smartbillingai.support.dto.CustomerSupportAnswerResponse;
import com.devrenanrodrigues.smartbillingai.support.dto.SupportSessionResponse;
import com.devrenanrodrigues.smartbillingai.support.security.UnauthorizedSupportAccessException;
import com.devrenanrodrigues.smartbillingai.support.service.CustomerSupportService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CustomerSupportController.class)
class CustomerSupportControllerTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-08T15:30:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerSupportService customerSupportService;

    @Test
    void shouldCreateSessionAndReturnCreated() throws Exception {
        UUID customerId = UUID.randomUUID();
        SupportSessionResponse response = new SupportSessionResponse(
                "encodedPayload.encodedSignature",
                FIXED_INSTANT,
                FIXED_INSTANT.plusSeconds(900)
        );

        when(customerSupportService.createSession(any(), any())).thenReturn(response);

        mockMvc.perform(post("/api/support/sessions")
                        .header("X-Internal-Api-Key", "operator-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": "%s"
                                }
                                """.formatted(customerId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").value("encodedPayload.encodedSignature"))
                .andExpect(jsonPath("$.issuedAt").value("2026-12-08T15:30:00Z"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-08T15:45:00Z"));
    }

    @Test
    void shouldReturnUnauthorizedWhenOperatorIsInvalidOnCreateSession() throws Exception {
        UUID customerId = UUID.randomUUID();

        when(customerSupportService.createSession(any(), any()))
                .thenThrow(new UnauthorizedSupportAccessException("Credenciais de operador interno ausentes ou inválidas."));

        mockMvc.perform(post("/api/support/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": "%s"
                                }
                                """.formatted(customerId)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Credenciais de operador interno ausentes ou inválidas."));
    }

    @Test
    void shouldReturnNotFoundWhenCustomerDoesNotExistOnCreateSession() throws Exception {
        UUID customerId = UUID.randomUUID();

        when(customerSupportService.createSession(any(), any()))
                .thenThrow(new ResourceNotFoundException("Cliente não encontrado."));

        mockMvc.perform(post("/api/support/sessions")
                        .header("X-Internal-Api-Key", "operator-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": "%s"
                                }
                                """.formatted(customerId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Cliente não encontrado."));
    }

    @Test
    void shouldReturnBadRequestWhenCreateSessionPayloadIsInvalid() throws Exception {
        mockMvc.perform(post("/api/support/sessions")
                        .header("X-Internal-Api-Key", "operator-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Dados inválidos na requisição."))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("customerId"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("O identificador do cliente é obrigatório."));

        verifyNoInteractions(customerSupportService);
    }

    @Test
    void shouldAnswerQuestionAndReturnOk() throws Exception {
        CustomerSupportAnswerResponse response = new CustomerSupportAnswerResponse(
                SupportTopic.PAYMENTS,
                "A fatura INV-ABCD23456789 possui R$ 150,00 aprovados via PIX e saldo restante de R$ 350,00.",
                List.of("INV-ABCD23456789")
        );

        when(customerSupportService.answerQuestion(any(), any())).thenReturn(response);

        mockMvc.perform(post("/api/support/questions")
                        .header("Authorization", "Bearer valid-session-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "Qual o status do meu pagamento?"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topic").value("PAYMENTS"))
                .andExpect(jsonPath("$.answer").value(response.answer()))
                .andExpect(jsonPath("$.referencedInvoiceCodes", hasSize(1)))
                .andExpect(jsonPath("$.referencedInvoiceCodes[0]").value("INV-ABCD23456789"));
    }

    @Test
    void shouldReturnUnauthorizedWhenCustomerSessionTokenIsInvalid() throws Exception {
        when(customerSupportService.answerQuestion(any(), any()))
                .thenThrow(new UnauthorizedSupportAccessException("Token de sessão de suporte ausente, inválido ou expirado."));

        mockMvc.perform(post("/api/support/questions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "Quais são minhas faturas?"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Token de sessão de suporte ausente, inválido ou expirado."));
    }

    @Test
    void shouldReturnBadRequestWhenQuestionIsBlankOrExceedsMaxLength() throws Exception {
        String tooLongQuestion = "a".repeat(CustomerSupportPromptBuilder.MAX_QUESTION_LENGTH + 1);

        mockMvc.perform(post("/api/support/questions")
                        .header("Authorization", "Bearer valid-session-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "   "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("question"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("A pergunta do cliente é obrigatória."));

        mockMvc.perform(post("/api/support/questions")
                        .header("Authorization", "Bearer valid-session-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "%s"
                                }
                                """.formatted(tooLongQuestion)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("question"))
                .andExpect(jsonPath("$.fieldErrors[0].message")
                        .value("A pergunta do cliente excede o limite de caracteres permitido."));

        verifyNoInteractions(customerSupportService);
    }

    @Test
    void shouldReturnServiceUnavailableWhenGeminiTimesOut() throws Exception {
        when(customerSupportService.answerQuestion(any(), any()))
                .thenThrow(new AiExecutionException(
                        AiErrorType.TIMEOUT,
                        "Tempo limite excedido ao consultar o serviço de inteligência artificial."
                ));

        mockMvc.perform(post("/api/support/questions")
                        .header("Authorization", "Bearer valid-session-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "Tenho faturas vencidas?"
                                }
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message")
                        .value("Tempo limite excedido ao consultar o serviço de inteligência artificial."));
    }

    @Test
    void shouldReturnBadGatewayWhenAiResponseValidationFails() throws Exception {
        when(customerSupportService.answerQuestion(any(), any()))
                .thenThrow(new AiResponseValidationException(
                        "A resposta da inteligência artificial não está em formato JSON válido."
                ));

        mockMvc.perform(post("/api/support/questions")
                        .header("Authorization", "Bearer valid-session-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "question": "Tenho faturas vencidas?"
                                }
                                """))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message")
                        .value("A resposta da inteligência artificial não está em formato JSON válido."));
    }
}
