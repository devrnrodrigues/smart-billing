package com.devrenanrodrigues.smartbillingai.intelligence.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentExecutionResult;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentType;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiOrchestrator;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsQuery;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsTool;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentFailurePatterns;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentPeriodComparison;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendDirection;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentTrendGranularity;
import com.devrenanrodrigues.smartbillingai.ai.tool.SampleConfidenceLevel;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.intelligence.agent.PaymentIntelligenceAiOutput;
import com.devrenanrodrigues.smartbillingai.intelligence.dto.AnalyzePaymentIntelligenceRequest;
import com.devrenanrodrigues.smartbillingai.intelligence.dto.PaymentIntelligenceReportResponse;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentHealthStatus;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentIntelligenceReport;
import com.devrenanrodrigues.smartbillingai.intelligence.repository.PaymentIntelligenceReportRepository;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class PaymentIntelligenceServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-08T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock
    private PaymentAnalyticsTool paymentAnalyticsTool;

    @Mock
    private AiOrchestrator aiOrchestrator;

    @Mock
    private PaymentIntelligencePersistenceService persistenceService;

    @Mock
    private PaymentIntelligenceReportRepository reportRepository;

    private PaymentIntelligenceService service;

    @BeforeEach
    void setUp() {
        service = new PaymentIntelligenceService(
                paymentAnalyticsTool,
                aiOrchestrator,
                persistenceService,
                reportRepository,
                FIXED_CLOCK
        );
    }

    @Test
    void shouldUseDefaultLast30DaysQueryAnalyticsOnceOrchestrateAndPersistAfterwards() {
        OffsetDateTime expectedEnd = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);
        OffsetDateTime expectedStart = expectedEnd.minusDays(30);
        PaymentAnalyticsContext context = buildContext(expectedStart, expectedEnd, null, 12L, 10L, SampleConfidenceLevel.SUFFICIENT);
        PaymentIntelligenceAiOutput aiOutput = buildAiOutput(PaymentHealthStatus.HEALTHY);
        PaymentIntelligenceReportResponse expectedResponse = buildResponse(UUID.randomUUID(), context, aiOutput);

        when(paymentAnalyticsTool.getAnalyticsContext(any(PaymentAnalyticsQuery.class))).thenReturn(context);
        when(aiOrchestrator.executePaymentIntelligenceAnalysis(any(UUID.class), eq(context)))
                .thenReturn(new AiAgentExecutionResult<>(
                        UUID.randomUUID(),
                        AiAgentType.PAYMENT_INTELLIGENCE_AGENT,
                        UUID.randomUUID(),
                        aiOutput,
                        "gemini-2.5-flash",
                        400L,
                        200,
                        90,
                        290
                ));
        when(persistenceService.saveReport(context, aiOutput)).thenReturn(expectedResponse);

        PaymentIntelligenceReportResponse response = service.analyze(null);

        assertThat(response).isEqualTo(expectedResponse);

        ArgumentCaptor<PaymentAnalyticsQuery> queryCaptor = ArgumentCaptor.forClass(PaymentAnalyticsQuery.class);
        verify(paymentAnalyticsTool, times(1)).getAnalyticsContext(queryCaptor.capture());
        assertThat(queryCaptor.getValue().periodStart()).isEqualTo(expectedStart);
        assertThat(queryCaptor.getValue().periodEnd()).isEqualTo(expectedEnd);
        assertThat(queryCaptor.getValue().paymentMethod()).isNull();

        InOrder order = inOrder(paymentAnalyticsTool, aiOrchestrator, persistenceService);
        order.verify(paymentAnalyticsTool).getAnalyticsContext(any(PaymentAnalyticsQuery.class));
        order.verify(aiOrchestrator).executePaymentIntelligenceAnalysis(any(UUID.class), eq(context));
        order.verify(persistenceService).saveReport(context, aiOutput);
    }

    @Test
    void shouldNormalizePaymentMethodAndAllowLowSampleAnalysis() {
        OffsetDateTime start = OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2026, 11, 20, 0, 0, 0, 0, ZoneOffset.UTC);
        AnalyzePaymentIntelligenceRequest request = new AnalyzePaymentIntelligenceRequest(start, end, "  pix  ");
        PaymentAnalyticsContext lowSampleContext = buildContext(start, end, "PIX", 3L, 3L, SampleConfidenceLevel.LOW_SAMPLE);
        PaymentIntelligenceAiOutput aiOutput = buildAiOutput(PaymentHealthStatus.ATTENTION);
        PaymentIntelligenceReportResponse expectedResponse = buildResponse(UUID.randomUUID(), lowSampleContext, aiOutput);

        when(paymentAnalyticsTool.getAnalyticsContext(new PaymentAnalyticsQuery(start, end, "PIX")))
                .thenReturn(lowSampleContext);
        when(aiOrchestrator.executePaymentIntelligenceAnalysis(any(UUID.class), eq(lowSampleContext)))
                .thenReturn(new AiAgentExecutionResult<>(
                        UUID.randomUUID(),
                        AiAgentType.PAYMENT_INTELLIGENCE_AGENT,
                        UUID.randomUUID(),
                        aiOutput,
                        "gemini-2.5-flash",
                        250L,
                        180,
                        80,
                        260
                ));
        when(persistenceService.saveReport(lowSampleContext, aiOutput)).thenReturn(expectedResponse);

        PaymentIntelligenceReportResponse response = service.analyze(request);

        assertThat(response.paymentMethodFilter()).isEqualTo("PIX");
        assertThat(response.metricsSnapshot().sampleConfidence()).isEqualTo(SampleConfidenceLevel.LOW_SAMPLE);
    }

    @Test
    void shouldThrowConflictAndSkipGeminiWhenNoProcessedPaymentsExist() {
        OffsetDateTime start = OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2026, 11, 20, 0, 0, 0, 0, ZoneOffset.UTC);
        AnalyzePaymentIntelligenceRequest request = new AnalyzePaymentIntelligenceRequest(start, end, "   ");

        PaymentAnalyticsContext emptyContext = buildContext(start, end, null, 0L, 0L, SampleConfidenceLevel.LOW_SAMPLE);
        when(paymentAnalyticsTool.getAnalyticsContext(any(PaymentAnalyticsQuery.class))).thenReturn(emptyContext);

        assertThatThrownBy(() -> service.analyze(request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não há pagamentos processados no período informado para gerar uma análise.");

        PaymentAnalyticsContext pendingOnlyContext = buildContext(start, end, null, 5L, 0L, SampleConfidenceLevel.LOW_SAMPLE);
        when(paymentAnalyticsTool.getAnalyticsContext(any(PaymentAnalyticsQuery.class))).thenReturn(pendingOnlyContext);

        assertThatThrownBy(() -> service.analyze(request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não há pagamentos processados no período informado para gerar uma análise.");

        verifyNoInteractions(aiOrchestrator, persistenceService);
    }

    @Test
    void shouldNotPersistReportWhenAiOrchestratorFails() {
        OffsetDateTime end = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);
        OffsetDateTime start = end.minusDays(30);
        PaymentAnalyticsContext context = buildContext(start, end, null, 10L, 10L, SampleConfidenceLevel.SUFFICIENT);
        AiExecutionException providerError = new AiExecutionException(
                AiErrorType.PROVIDER_ERROR,
                "O serviço de inteligência artificial retornou um erro inesperado."
        );

        when(paymentAnalyticsTool.getAnalyticsContext(any(PaymentAnalyticsQuery.class))).thenReturn(context);
        when(aiOrchestrator.executePaymentIntelligenceAnalysis(any(UUID.class), eq(context)))
                .thenThrow(providerError);

        assertThatThrownBy(() -> service.analyze(AnalyzePaymentIntelligenceRequest.empty()))
                .isSameAs(providerError);

        verifyNoInteractions(persistenceService);
    }

    @Test
    void shouldValidatePeriodBoundariesAndPaymentMethodRules() {
        OffsetDateTime base = OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC);

        assertThatThrownBy(() -> service.analyze(new AnalyzePaymentIntelligenceRequest(base, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Informe tanto a data inicial quanto a data final do período.");

        assertThatThrownBy(() -> service.analyze(new AnalyzePaymentIntelligenceRequest(base, base, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A data inicial deve ser anterior à data final.");

        assertThatThrownBy(() -> service.analyze(new AnalyzePaymentIntelligenceRequest(base, base.plusDays(366), null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O período máximo permitido para análise é de 365 dias.");

        assertThatThrownBy(() -> service.analyze(new AnalyzePaymentIntelligenceRequest(base, base.plusDays(10), "A".repeat(51))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O método de pagamento deve ter no máximo 50 caracteres.");

        verifyNoInteractions(paymentAnalyticsTool, aiOrchestrator, persistenceService);
    }

    @Test
    void shouldEnsureAnalyzeMethodHasNoOpenTransactionWhilePersistenceServiceIsTransactional() throws NoSuchMethodException {
        Method analyzeMethod = PaymentIntelligenceService.class.getMethod(
                "analyze",
                AnalyzePaymentIntelligenceRequest.class
        );
        Method saveMethod = PaymentIntelligencePersistenceService.class.getMethod(
                "saveReport",
                PaymentAnalyticsContext.class,
                PaymentIntelligenceAiOutput.class
        );

        assertThat(PaymentIntelligenceService.class.getAnnotation(Transactional.class)).isNull();
        assertThat(analyzeMethod.getAnnotation(Transactional.class)).isNull();

        Transactional persistenceTransactional = saveMethod.getAnnotation(Transactional.class);
        assertThat(persistenceTransactional).isNotNull();
        assertThat(persistenceTransactional.readOnly()).isFalse();
    }

    @Test
    void shouldListReportsOrderedByCreatedAtDescAndFindById() {
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        PaymentIntelligenceReport newer = buildReportEntity(firstId, PaymentHealthStatus.HEALTHY);
        PaymentIntelligenceReport older = buildReportEntity(secondId, PaymentHealthStatus.ATTENTION);

        when(reportRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))).thenReturn(List.of(newer, older));
        when(reportRepository.findById(firstId)).thenReturn(Optional.of(newer));
        when(reportRepository.findById(secondId)).thenReturn(Optional.empty());

        List<PaymentIntelligenceReportResponse> list = service.findAll();
        assertThat(list).extracting(PaymentIntelligenceReportResponse::id).containsExactly(firstId, secondId);

        PaymentIntelligenceReportResponse found = service.findById(firstId);
        assertThat(found.id()).isEqualTo(firstId);
        assertThat(found.healthStatus()).isEqualTo(PaymentHealthStatus.HEALTHY);

        assertThatThrownBy(() -> service.findById(secondId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Relatório de inteligência de pagamentos não encontrado.");
    }

    private PaymentAnalyticsContext buildContext(
            OffsetDateTime start,
            OffsetDateTime end,
            String methodFilter,
            long total,
            long decided,
            SampleConfidenceLevel confidence
    ) {
        return new PaymentAnalyticsContext(
                start,
                end,
                30L,
                methodFilter,
                confidence,
                total,
                decided,
                decided,
                0L,
                total - decided,
                0L,
                decided > 0 ? new BigDecimal("100.00") : new BigDecimal("0.00"),
                new BigDecimal("0.00"),
                new BigDecimal("0.00"),
                new BigDecimal("0.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("0.00"),
                new BigDecimal("0.00"),
                new BigDecimal("0.00"),
                new BigDecimal("100.00"),
                PaymentTrendGranularity.DAILY,
                PaymentTrendDirection.STABLE,
                List.of(),
                List.of(),
                new PaymentFailurePatterns(0L, 0L, new BigDecimal("0.00"), null, null),
                new PaymentPeriodComparison(0L, new BigDecimal("0.00"), null, new BigDecimal("0.00"), null)
        );
    }

    private PaymentIntelligenceAiOutput buildAiOutput(PaymentHealthStatus status) {
        return new PaymentIntelligenceAiOutput(
                status,
                "Resumo executivo da análise.",
                List.of("Taxa de aprovação estável."),
                List.of(),
                List.of("Manter monitoramento de métodos de pagamento.")
        );
    }

    private PaymentIntelligenceReportResponse buildResponse(
            UUID id,
            PaymentAnalyticsContext context,
            PaymentIntelligenceAiOutput output
    ) {
        return new PaymentIntelligenceReportResponse(
                id,
                context.periodStart(),
                context.periodEnd(),
                context.appliedPaymentMethodFilter(),
                context.totalTransactions(),
                context.decidedTransactions(),
                context.approvalRate(),
                context.declineRate(),
                context.approvedVolume(),
                output.healthStatus(),
                output.executiveSummary(),
                output.keyFindings(),
                output.detectedRisks(),
                output.recommendations(),
                context,
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC)
        );
    }

    private PaymentIntelligenceReport buildReportEntity(UUID id, PaymentHealthStatus status) {
        OffsetDateTime end = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);
        OffsetDateTime start = end.minusDays(30);
        PaymentAnalyticsContext context = buildContext(start, end, null, 10L, 10L, SampleConfidenceLevel.SUFFICIENT);

        PaymentIntelligenceReport report = new PaymentIntelligenceReport();
        report.setId(id);
        report.setPeriodStart(start);
        report.setPeriodEnd(end);
        report.setTotalTransactions(10L);
        report.setDecidedTransactions(10L);
        report.setApprovalRate(new BigDecimal("100.00"));
        report.setDeclineRate(new BigDecimal("0.00"));
        report.setApprovedVolume(new BigDecimal("1000.00"));
        report.setHealthStatus(status);
        report.setExecutiveSummary("Resumo executivo.");
        report.setKeyFindings(List.of("Achado 1."));
        report.setDetectedRisks(List.of());
        report.setRecommendations(List.of("Recomendação 1."));
        report.setMetricsSnapshot(context);
        report.setCreatedAt(end);
        return report;
    }
}
