package com.devrenanrodrigues.smartbillingai.recovery.controller;

import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.recovery.dto.RecoveryRecommendationResponse;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RiskLevel;
import com.devrenanrodrigues.smartbillingai.recovery.service.RecoveryService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RecoveryController.class)
class RecoveryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RecoveryService recoveryService;

    @Test
    void shouldAnalyzeInvoiceAndReturnCreatedWithLocationHeader() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        UUID recommendationId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        RecoveryRecommendationResponse response = buildResponse(recommendationId, invoiceId, customerId, RiskLevel.HIGH);

        when(recoveryService.analyzeInvoice(invoiceId)).thenReturn(response);

        mockMvc.perform(post("/api/recovery/invoices/{invoiceId}/analyze", invoiceId))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/recovery/recommendations/" + recommendationId)))
                .andExpect(jsonPath("$.id").value(recommendationId.toString()))
                .andExpect(jsonPath("$.invoiceId").value(invoiceId.toString()))
                .andExpect(jsonPath("$.customerId").value(customerId.toString()))
                .andExpect(jsonPath("$.customerName").value("Maria Oliveira"))
                .andExpect(jsonPath("$.riskLevel").value("HIGH"))
                .andExpect(jsonPath("$.recommendation").value("Realizar contato direto com o financeiro."))
                .andExpect(jsonPath("$.generatedMessage").value("Olá Maria Oliveira, sua fatura está em aberto."));
    }

    @Test
    void shouldReturnNotFoundWhenAnalyzingNonExistentInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();

        when(recoveryService.analyzeInvoice(invoiceId))
                .thenThrow(new ResourceNotFoundException("Fatura não encontrada."));

        mockMvc.perform(post("/api/recovery/invoices/{invoiceId}/analyze", invoiceId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Fatura não encontrada."));
    }

    @Test
    void shouldReturnConflictWhenAnalyzingIneligibleInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();

        when(recoveryService.analyzeInvoice(invoiceId))
                .thenThrow(new ConflictException("A fatura ainda não está vencida para análise de recuperação."));

        mockMvc.perform(post("/api/recovery/invoices/{invoiceId}/analyze", invoiceId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("A fatura ainda não está vencida para análise de recuperação."));
    }

    @Test
    void shouldReturnServiceUnavailableWhenGeminiTimesOut() throws Exception {
        UUID invoiceId = UUID.randomUUID();

        when(recoveryService.analyzeInvoice(invoiceId))
                .thenThrow(new AiExecutionException(
                        AiErrorType.TIMEOUT,
                        "Tempo limite excedido ao consultar o serviço de inteligência artificial."
                ));

        mockMvc.perform(post("/api/recovery/invoices/{invoiceId}/analyze", invoiceId))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message")
                        .value("Tempo limite excedido ao consultar o serviço de inteligência artificial."));
    }

    @Test
    void shouldReturnBadGatewayWhenAiResponseValidationFails() throws Exception {
        UUID invoiceId = UUID.randomUUID();

        when(recoveryService.analyzeInvoice(invoiceId))
                .thenThrow(new AiResponseValidationException(
                        "A resposta da inteligência artificial não está em formato JSON válido."
                ));

        mockMvc.perform(post("/api/recovery/invoices/{invoiceId}/analyze", invoiceId))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message")
                        .value("A resposta da inteligência artificial não está em formato JSON válido."));
    }

    @Test
    void shouldReturnBadRequestWhenAnalyzeInvoiceIdIsInvalidUuid() throws Exception {
        mockMvc.perform(post("/api/recovery/invoices/{invoiceId}/analyze", "invalid-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("O parâmetro 'invoiceId' deve ser um UUID válido."));

        verifyNoInteractions(recoveryService);
    }

    @Test
    void shouldReturnAllRecommendations() throws Exception {
        RecoveryRecommendationResponse first = buildResponse(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                RiskLevel.HIGH
        );
        RecoveryRecommendationResponse second = buildResponse(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                RiskLevel.LOW
        );

        when(recoveryService.findAll()).thenReturn(List.of(first, second));

        mockMvc.perform(get("/api/recovery/recommendations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].riskLevel").value("HIGH"))
                .andExpect(jsonPath("$[1].riskLevel").value("LOW"));
    }

    @Test
    void shouldReturnRecommendationById() throws Exception {
        UUID recommendationId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        RecoveryRecommendationResponse response = buildResponse(recommendationId, invoiceId, customerId, RiskLevel.MEDIUM);

        when(recoveryService.findById(recommendationId)).thenReturn(response);

        mockMvc.perform(get("/api/recovery/recommendations/{id}", recommendationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(recommendationId.toString()))
                .andExpect(jsonPath("$.riskLevel").value("MEDIUM"));
    }

    @Test
    void shouldReturnNotFoundWhenRecommendationDoesNotExist() throws Exception {
        UUID recommendationId = UUID.randomUUID();

        when(recoveryService.findById(recommendationId))
                .thenThrow(new ResourceNotFoundException("Recomendação de recuperação não encontrada."));

        mockMvc.perform(get("/api/recovery/recommendations/{id}", recommendationId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Recomendação de recuperação não encontrada."));
    }

    @Test
    void shouldReturnBadRequestWhenRecommendationIdIsInvalidUuid() throws Exception {
        mockMvc.perform(get("/api/recovery/recommendations/{id}", "invalid-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("O parâmetro 'id' deve ser um UUID válido."));

        verifyNoInteractions(recoveryService);
    }

    @Test
    void shouldReturnRecommendationsByInvoiceId() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        RecoveryRecommendationResponse response = buildResponse(
                UUID.randomUUID(),
                invoiceId,
                UUID.randomUUID(),
                RiskLevel.HIGH
        );

        when(recoveryService.findByInvoiceId(invoiceId)).thenReturn(List.of(response));

        mockMvc.perform(get("/api/recovery/invoices/{invoiceId}/recommendations", invoiceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].invoiceId").value(invoiceId.toString()));
    }

    @Test
    void shouldReturnNotFoundWhenListingRecommendationsForNonExistentInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();

        when(recoveryService.findByInvoiceId(invoiceId))
                .thenThrow(new ResourceNotFoundException("Fatura não encontrada."));

        mockMvc.perform(get("/api/recovery/invoices/{invoiceId}/recommendations", invoiceId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Fatura não encontrada."));
    }

    private RecoveryRecommendationResponse buildResponse(
            UUID id,
            UUID invoiceId,
            UUID customerId,
            RiskLevel riskLevel
    ) {
        return new RecoveryRecommendationResponse(
                id,
                invoiceId,
                customerId,
                "Maria Oliveira",
                riskLevel,
                "Realizar contato direto com o financeiro.",
                "Olá Maria Oliveira, sua fatura está em aberto.",
                OffsetDateTime.now()
        );
    }
}
