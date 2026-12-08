package com.devrenanrodrigues.smartbillingai.intelligence.service;

import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentExecutionResult;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiOrchestrator;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsQuery;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsTool;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.intelligence.agent.PaymentIntelligenceAiOutput;
import com.devrenanrodrigues.smartbillingai.intelligence.dto.AnalyzePaymentIntelligenceRequest;
import com.devrenanrodrigues.smartbillingai.intelligence.dto.PaymentIntelligenceReportResponse;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentIntelligenceReport;
import com.devrenanrodrigues.smartbillingai.intelligence.repository.PaymentIntelligenceReportRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentIntelligenceService {

    public static final long DEFAULT_PERIOD_DAYS = 30L;

    private static final String INSUFFICIENT_PROCESSED_DATA_MESSAGE = "Não há pagamentos processados no período informado para gerar uma análise.";
    private static final String REPORT_NOT_FOUND_MESSAGE = "Relatório de inteligência de pagamentos não encontrado.";
    private static final String INCONSISTENT_DATE_PAIR_MESSAGE = "Informe tanto a data inicial quanto a data final do período.";
    private static final String INVALID_DATE_ORDER_MESSAGE = "A data inicial deve ser anterior à data final.";
    private static final String MAX_PERIOD_EXCEEDED_MESSAGE = "O período máximo permitido para análise é de 365 dias.";
    private static final String PAYMENT_METHOD_TOO_LONG_MESSAGE = "O método de pagamento deve ter no máximo 50 caracteres.";
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final PaymentAnalyticsTool paymentAnalyticsTool;
    private final AiOrchestrator aiOrchestrator;
    private final PaymentIntelligencePersistenceService persistenceService;
    private final PaymentIntelligenceReportRepository reportRepository;
    private final Clock clock;

    @Autowired
    public PaymentIntelligenceService(
            PaymentAnalyticsTool paymentAnalyticsTool,
            AiOrchestrator aiOrchestrator,
            PaymentIntelligencePersistenceService persistenceService,
            PaymentIntelligenceReportRepository reportRepository
    ) {
        this(
                paymentAnalyticsTool,
                aiOrchestrator,
                persistenceService,
                reportRepository,
                Clock.systemDefaultZone()
        );
    }

    PaymentIntelligenceService(
            PaymentAnalyticsTool paymentAnalyticsTool,
            AiOrchestrator aiOrchestrator,
            PaymentIntelligencePersistenceService persistenceService,
            PaymentIntelligenceReportRepository reportRepository,
            Clock clock
    ) {
        this.paymentAnalyticsTool = paymentAnalyticsTool;
        this.aiOrchestrator = aiOrchestrator;
        this.persistenceService = persistenceService;
        this.reportRepository = reportRepository;
        this.clock = clock;
    }

    public PaymentIntelligenceReportResponse analyze(AnalyzePaymentIntelligenceRequest request) {
        AnalyzePaymentIntelligenceRequest effectiveRequest = request != null
                ? request
                : AnalyzePaymentIntelligenceRequest.empty();

        PaymentAnalyticsQuery query = buildValidatedQuery(effectiveRequest);
        PaymentAnalyticsContext context = paymentAnalyticsTool.getAnalyticsContext(query);

        if (context.totalTransactions() == 0L || context.decidedTransactions() == 0L) {
            throw new ConflictException(INSUFFICIENT_PROCESSED_DATA_MESSAGE);
        }

        UUID analysisReferenceId = UUID.randomUUID();
        AiAgentExecutionResult<PaymentIntelligenceAiOutput> executionResult =
                aiOrchestrator.executePaymentIntelligenceAnalysis(analysisReferenceId, context);

        return persistenceService.saveReport(context, executionResult.result());
    }

    @Transactional(readOnly = true)
    public List<PaymentIntelligenceReportResponse> findAll() {
        return reportRepository.findAll(DEFAULT_SORT)
                .stream()
                .map(PaymentIntelligenceReportResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public PaymentIntelligenceReportResponse findById(UUID id) {
        PaymentIntelligenceReport report = reportRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(REPORT_NOT_FOUND_MESSAGE));
        return PaymentIntelligenceReportResponse.fromEntity(report);
    }

    private PaymentAnalyticsQuery buildValidatedQuery(AnalyzePaymentIntelligenceRequest request) {
        if (!request.isDatePairConsistent()) {
            throw new IllegalArgumentException(INCONSISTENT_DATE_PAIR_MESSAGE);
        }
        if (!request.isDateOrderValid()) {
            throw new IllegalArgumentException(INVALID_DATE_ORDER_MESSAGE);
        }
        if (!request.isPeriodWithinMaximumLimit()) {
            throw new IllegalArgumentException(MAX_PERIOD_EXCEEDED_MESSAGE);
        }
        if (request.paymentMethod() != null && request.paymentMethod().length() > 50) {
            throw new IllegalArgumentException(PAYMENT_METHOD_TOO_LONG_MESSAGE);
        }

        OffsetDateTime periodStart;
        OffsetDateTime periodEnd;
        if (request.startDate() == null && request.endDate() == null) {
            periodEnd = OffsetDateTime.now(clock);
            periodStart = periodEnd.minus(Duration.ofDays(DEFAULT_PERIOD_DAYS));
        } else {
            periodStart = request.startDate();
            periodEnd = request.endDate();
        }

        return new PaymentAnalyticsQuery(periodStart, periodEnd, request.paymentMethod());
    }
}
