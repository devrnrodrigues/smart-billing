package com.devrenanrodrigues.smartbillingai.reconciliation.service;

import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentExecutionResult;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiOrchestrator;
import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContextTool;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.reconciliation.agent.ReconciliationAiOutput;
import com.devrenanrodrigues.smartbillingai.reconciliation.dto.ReconciliationReportResponse;
import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationReport;
import com.devrenanrodrigues.smartbillingai.reconciliation.repository.ReconciliationReportRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReconciliationService {

    private static final String NO_INVOICES_TO_RECONCILE_MESSAGE =
            "Não há faturas cadastradas para executar a conciliação financeira.";
    private static final String REPORT_NOT_FOUND_MESSAGE =
            "Relatório de conciliação financeira não encontrado.";
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final ReconciliationContextTool reconciliationContextTool;
    private final AiOrchestrator aiOrchestrator;
    private final ReconciliationPersistenceService persistenceService;
    private final ReconciliationReportRepository reportRepository;

    public ReconciliationService(
            ReconciliationContextTool reconciliationContextTool,
            AiOrchestrator aiOrchestrator,
            ReconciliationPersistenceService persistenceService,
            ReconciliationReportRepository reportRepository
    ) {
        this.reconciliationContextTool = reconciliationContextTool;
        this.aiOrchestrator = aiOrchestrator;
        this.persistenceService = persistenceService;
        this.reportRepository = reportRepository;
    }

    public ReconciliationReportResponse runReconciliation() {
        ReconciliationContext context = reconciliationContextTool.getReconciliationContext();
        if (context.totalInvoices() == 0L) {
            throw new ConflictException(NO_INVOICES_TO_RECONCILE_MESSAGE);
        }

        UUID reconciliationReferenceId = UUID.randomUUID();
        AiAgentExecutionResult<ReconciliationAiOutput> executionResult =
                aiOrchestrator.executeReconciliationAnalysis(reconciliationReferenceId, context);

        return persistenceService.saveReport(context, executionResult.result());
    }

    @Transactional(readOnly = true)
    public List<ReconciliationReportResponse> findAll() {
        return reportRepository.findAll(DEFAULT_SORT)
                .stream()
                .map(ReconciliationReportResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public ReconciliationReportResponse findById(UUID id) {
        ReconciliationReport report = reportRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(REPORT_NOT_FOUND_MESSAGE));
        return ReconciliationReportResponse.fromEntity(report);
    }
}
