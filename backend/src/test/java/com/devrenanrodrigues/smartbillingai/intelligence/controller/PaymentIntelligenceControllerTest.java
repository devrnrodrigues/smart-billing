package com.devrenanrodrigues.smartbillingai.intelligence.controller;

import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentFailurePatterns;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentPeriodComparison;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendDirection;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendGranularity;
import com.devrenanrodrigues.smartbillingai.ai.tool.SampleConfidenceLevel;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.intelligence.dto.AnalyzePaymentIntelligenceRequest;
import com.devrenanrodrigues.smartbillingai.intelligence.dto.PaymentIntelligenceReportResponse;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentHealthStatus;
import com.devrenanrodrigues.smartbillingai.intelligence.service.PaymentIntelligenceService;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@WebMvcTest(PaymentIntelligenceController.class)
class PaymentIntelligenceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PaymentIntelligenceService paymentIntelligenceService;

    @Test
    void shouldAnalyzeAndReturnCreatedWithLocationHeader() throws Exception {
        UUID reportId = UUID.randomUUID();
        OffsetDateTime start = OffsetDateTime.of(2026, 11, 8, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2026, 12, 8, 0, 0, 0, 0, ZoneOffset.UTC);
        AnalyzePaymentIntelligenceRequest request = new AnalyzePaymentIntelligenceRequest(start, end, "pix");
        PaymentIntelligenceReportResponse response = buildResponse(reportId, start, end, "PIX", PaymentHealthStatus.HEALTHY);

        when(paymentIntelligenceService.analyze(any())).thenReturn(response);

        mockMvc.perform(post("/api/payment-intelligence/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/payment-intelligence/reports/" + reportId)))
                .andExpect(jsonPath("$.id").value(reportId.toString()))
                .andExpect(jsonPath("$.paymentMethodFilter").value("PIX"))
                .andExpect(jsonPath("$.healthStatus").value("HEALTHY"))
                .andExpect(jsonPath("$.approvalRate").value(85.00))
                .andExpect(jsonPath("$.keyFindings", hasSize(1)))
                .andExpect(jsonPath("$.recommendations", hasSize(1)))
                .andExpect(jsonPath("$.metricsSnapshot.approvalRate").value(85.00));
    }

    @Test
    void shouldAllowAnalyzeWithoutRequestBodyUsingDefaultPeriod() throws Exception {
        UUID reportId = UUID.randomUUID();
        OffsetDateTime end = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime start = end.minusDays(30);
        PaymentIntelligenceReportResponse response = buildResponse(reportId, start, end, null, PaymentHealthStatus.ATTENTION);

        when(paymentIntelligenceService.analyze(null)).thenReturn(response);

        mockMvc.perform(post("/api/payment-intelligence/analyze"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/payment-intelligence/reports/" + reportId)))
                .andExpect(jsonPath("$.id").value(reportId.toString()));
    }

    @Test
    void shouldReturnBadRequestWhenOnlyOneDateIsProvided() throws Exception {
        AnalyzePaymentIntelligenceRequest request = new AnalyzePaymentIntelligenceRequest(
                OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC),
                null,
                null
        );

        mockMvc.perform(post("/api/payment-intelligence/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors[0].message")
                        .value("Informe tanto a data inicial quanto a data final do período."));

        verifyNoInteractions(paymentIntelligenceService);
    }

    @Test
    void shouldReturnBadRequestWhenStartDateIsEqualOrAfterEndDate() throws Exception {
        OffsetDateTime date = OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        AnalyzePaymentIntelligenceRequest request = new AnalyzePaymentIntelligenceRequest(date, date, null);

        mockMvc.perform(post("/api/payment-intelligence/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors[0].message")
                        .value("A data inicial deve ser anterior à data final."));

        verifyNoInteractions(paymentIntelligenceService);
    }

    @Test
    void shouldReturnBadRequestWhenPeriodExceeds365Days() throws Exception {
        OffsetDateTime start = OffsetDateTime.of(2025, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = start.plusDays(366);
        AnalyzePaymentIntelligenceRequest request = new AnalyzePaymentIntelligenceRequest(start, end, null);

        mockMvc.perform(post("/api/payment-intelligence/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors[0].message")
                        .value("O período máximo permitido para análise é de 365 dias."));

        verifyNoInteractions(paymentIntelligenceService);
    }

    @Test
    void shouldReturnBadRequestWhenPaymentMethodExceeds50Characters() throws Exception {
        AnalyzePaymentIntelligenceRequest request = new AnalyzePaymentIntelligenceRequest(null, null, "A".repeat(51));

        mockMvc.perform(post("/api/payment-intelligence/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("paymentMethod"))
                .andExpect(jsonPath("$.fieldErrors[0].message")
                        .value("O método de pagamento deve ter no máximo 50 caracteres."));

        verifyNoInteractions(paymentIntelligenceService);
    }

    @Test
    void shouldReturnConflictWhenNoProcessedPaymentsExistInPeriod() throws Exception {
        when(paymentIntelligenceService.analyze(any()))
                .thenThrow(new ConflictException("Não há pagamentos processados no período informado para gerar uma análise."));

        mockMvc.perform(post("/api/payment-intelligence/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message")
                        .value("Não há pagamentos processados no período informado para gerar uma análise."));
    }

    @Test
    void shouldReturnServiceUnavailableWhenGeminiTimesOut() throws Exception {
        when(paymentIntelligenceService.analyze(any()))
                .thenThrow(new AiExecutionException(
                        AiErrorType.TIMEOUT,
                        "Tempo limite excedido ao consultar o serviço de inteligência artificial."
                ));

        mockMvc.perform(post("/api/payment-intelligence/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    void shouldListReportsAndReturnOk() throws Exception {
        OffsetDateTime end = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime start = end.minusDays(30);
        PaymentIntelligenceReportResponse first = buildResponse(UUID.randomUUID(), start, end, null, PaymentHealthStatus.HEALTHY);
        PaymentIntelligenceReportResponse second = buildResponse(UUID.randomUUID(), start, end, "PIX", PaymentHealthStatus.ATTENTION);

        when(paymentIntelligenceService.findAll()).thenReturn(List.of(first, second));

        mockMvc.perform(get("/api/payment-intelligence/reports"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].healthStatus").value("HEALTHY"))
                .andExpect(jsonPath("$[1].healthStatus").value("ATTENTION"));
    }

    @Test
    void shouldGetReportByIdAndHandleNotFoundAndInvalidUuid() throws Exception {
        UUID existingId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        OffsetDateTime end = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime start = end.minusDays(30);
        PaymentIntelligenceReportResponse response = buildResponse(existingId, start, end, null, PaymentHealthStatus.CRITICAL);

        when(paymentIntelligenceService.findById(existingId)).thenReturn(response);
        when(paymentIntelligenceService.findById(missingId))
                .thenThrow(new ResourceNotFoundException("Relatório de inteligência de pagamentos não encontrado."));

        mockMvc.perform(get("/api/payment-intelligence/reports/{id}", existingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(existingId.toString()))
                .andExpect(jsonPath("$.healthStatus").value("CRITICAL"));

        mockMvc.perform(get("/api/payment-intelligence/reports/{id}", missingId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Relatório de inteligência de pagamentos não encontrado."));

        mockMvc.perform(get("/api/payment-intelligence/reports/{id}", "invalid-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("O parâmetro 'id' deve ser um UUID válido."));
    }

    private PaymentIntelligenceReportResponse buildResponse(
            UUID id,
            OffsetDateTime start,
            OffsetDateTime end,
            String methodFilter,
            PaymentHealthStatus status
    ) {
        PaymentAnalyticsContext snapshot = new PaymentAnalyticsContext(
                start,
                end,
                30L,
                methodFilter,
                SampleConfidenceLevel.SUFFICIENT,
                12L,
                10L,
                8L,
                2L,
                1L,
                1L,
                new BigDecimal("85.00"),
                new BigDecimal("15.00"),
                new BigDecimal("11.11"),
                new BigDecimal("8.33"),
                new BigDecimal("1500.00"),
                new BigDecimal("1200.00"),
                new BigDecimal("200.00"),
                new BigDecimal("50.00"),
                new BigDecimal("50.00"),
                new BigDecimal("150.00"),
                PaymentTrendGranularity.DAILY,
                PaymentTrendDirection.STABLE,
                List.of(),
                List.of(),
                new PaymentFailurePatterns(1L, 1L, new BigDecimal("50.00"), "CREDIT_CARD", new BigDecimal("20.00")),
                new PaymentPeriodComparison(10L, new BigDecimal("84.00"), new BigDecimal("1.00"), new BigDecimal("1100.00"), new BigDecimal("9.09"))
        );

        return new PaymentIntelligenceReportResponse(
                id,
                start,
                end,
                methodFilter,
                12L,
                10L,
                new BigDecimal("85.00"),
                new BigDecimal("15.00"),
                new BigDecimal("1200.00"),
                status,
                "Resumo executivo do período.",
                List.of("Taxa de aprovação em 85,00%."),
                List.of("Recusas pontuais em cartão."),
                List.of("Acompanhar métodos com maior recusa."),
                snapshot,
                OffsetDateTime.now(ZoneOffset.UTC)
        );
    }
}
