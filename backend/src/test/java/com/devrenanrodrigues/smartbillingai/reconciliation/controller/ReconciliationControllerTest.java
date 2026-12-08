package com.devrenanrodrigues.smartbillingai.reconciliation.controller;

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
import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContext;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.reconciliation.dto.ReconciliationReportResponse;
import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationStatus;
import com.devrenanrodrigues.smartbillingai.reconciliation.service.ReconciliationService;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ReconciliationController.class)
class ReconciliationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReconciliationService reconciliationService;

    @Test
    void shouldRunReconciliationAndReturnCreatedWithLocationHeader() throws Exception {
        UUID reportId = UUID.randomUUID();
        ReconciliationReportResponse response = buildResponse(reportId, ReconciliationStatus.ATTENTION);

        when(reconciliationService.runReconciliation()).thenReturn(response);

        mockMvc.perform(post("/api/reconciliation/run"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/reconciliation/reports/" + reportId)))
                .andExpect(jsonPath("$.id").value(reportId.toString()))
                .andExpect(jsonPath("$.totalInvoices").value(10))
                .andExpect(jsonPath("$.divergentInvoices").value(2))
                .andExpect(jsonPath("$.overallStatus").value("ATTENTION"));
    }

    @Test
    void shouldReturnConflictWhenNoInvoicesExistOnRunReconciliation() throws Exception {
        when(reconciliationService.runReconciliation())
                .thenThrow(new ConflictException("Não há faturas cadastradas para executar a conciliação financeira."));

        mockMvc.perform(post("/api/reconciliation/run"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message")
                        .value("Não há faturas cadastradas para executar a conciliação financeira."));
    }

    @Test
    void shouldReturnServiceUnavailableWhenGeminiTimesOut() throws Exception {
        when(reconciliationService.runReconciliation())
                .thenThrow(new AiExecutionException(
                        AiErrorType.TIMEOUT,
                        "Tempo limite excedido ao consultar o serviço de inteligência artificial."
                ));

        mockMvc.perform(post("/api/reconciliation/run"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    void shouldReturnBadGatewayWhenAiResponseValidationFails() throws Exception {
        when(reconciliationService.runReconciliation())
                .thenThrow(new AiResponseValidationException(
                        "A resposta da inteligência artificial não está em formato JSON válido."
                ));

        mockMvc.perform(post("/api/reconciliation/run"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    void shouldListAllReconciliationReports() throws Exception {
        ReconciliationReportResponse first = buildResponse(UUID.randomUUID(), ReconciliationStatus.RECONCILED);
        ReconciliationReportResponse second = buildResponse(UUID.randomUUID(), ReconciliationStatus.CRITICAL);

        when(reconciliationService.findAll()).thenReturn(List.of(first, second));

        mockMvc.perform(get("/api/reconciliation/reports"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].overallStatus").value("RECONCILED"))
                .andExpect(jsonPath("$[1].overallStatus").value("CRITICAL"));
    }

    @Test
    void shouldReturnReconciliationReportById() throws Exception {
        UUID reportId = UUID.randomUUID();
        ReconciliationReportResponse response = buildResponse(reportId, ReconciliationStatus.RECONCILED);

        when(reconciliationService.findById(reportId)).thenReturn(response);

        mockMvc.perform(get("/api/reconciliation/reports/{id}", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(reportId.toString()))
                .andExpect(jsonPath("$.overallStatus").value("RECONCILED"));
    }

    @Test
    void shouldReturnNotFoundWhenReportDoesNotExist() throws Exception {
        UUID missingId = UUID.randomUUID();
        when(reconciliationService.findById(missingId))
                .thenThrow(new ResourceNotFoundException("Relatório de conciliação financeira não encontrado."));

        mockMvc.perform(get("/api/reconciliation/reports/{id}", missingId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void shouldReturnBadRequestWhenReportIdIsInvalidUuid() throws Exception {
        mockMvc.perform(get("/api/reconciliation/reports/{id}", "invalid-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("O parâmetro 'id' deve ser um UUID válido."));

        verifyNoInteractions(reconciliationService);
    }

    private ReconciliationReportResponse buildResponse(UUID id, ReconciliationStatus status) {
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 8, 16, 0, 0, 0, ZoneOffset.UTC);
        ReconciliationContext snapshot = new ReconciliationContext(
                now,
                10L,
                8L,
                2L,
                2L,
                1L,
                1L,
                0L,
                0L,
                new BigDecimal("2000.00"),
                new BigDecimal("1950.00"),
                false,
                List.of()
        );
        return new ReconciliationReportResponse(
                id,
                10L,
                8L,
                2L,
                2L,
                new BigDecimal("2000.00"),
                new BigDecimal("1950.00"),
                status,
                "Resumo executivo de conciliação.",
                List.of("Achado 1"),
                List.of("Ação 1"),
                snapshot,
                now
        );
    }
}
