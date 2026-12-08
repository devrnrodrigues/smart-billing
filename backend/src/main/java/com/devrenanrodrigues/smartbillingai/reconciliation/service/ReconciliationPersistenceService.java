package com.devrenanrodrigues.smartbillingai.reconciliation.service;

import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContext;
import com.devrenanrodrigues.smartbillingai.reconciliation.agent.ReconciliationAiOutput;
import com.devrenanrodrigues.smartbillingai.reconciliation.dto.ReconciliationReportResponse;
import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationReport;
import com.devrenanrodrigues.smartbillingai.reconciliation.repository.ReconciliationReportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReconciliationPersistenceService {

    private final ReconciliationReportRepository reportRepository;

    public ReconciliationPersistenceService(ReconciliationReportRepository reportRepository) {
        this.reportRepository = reportRepository;
    }

    @Transactional
    public ReconciliationReportResponse saveReport(
            ReconciliationContext context,
            ReconciliationAiOutput aiOutput
    ) {
        ReconciliationReport report = new ReconciliationReport();
        report.setTotalInvoices(context.totalInvoices());
        report.setReconciledInvoices(context.reconciledInvoices());
        report.setDivergentInvoices(context.divergentInvoices());
        report.setTotalDivergences(context.totalDivergences());
        report.setTotalBilledAmount(context.totalBilledAmount());
        report.setTotalApprovedPaidAmount(context.totalApprovedPaidAmount());
        report.setOverallStatus(aiOutput.overallStatus());
        report.setExecutiveSummary(aiOutput.executiveSummary());
        report.setKeyFindings(aiOutput.keyFindings());
        report.setRecommendedActions(aiOutput.recommendedActions());
        report.setReconciliationSnapshot(context);

        ReconciliationReport saved = reportRepository.saveAndFlush(report);
        return ReconciliationReportResponse.fromEntity(saved);
    }
}
