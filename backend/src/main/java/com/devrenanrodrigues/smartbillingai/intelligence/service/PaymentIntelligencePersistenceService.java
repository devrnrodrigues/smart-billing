package com.devrenanrodrigues.smartbillingai.intelligence.service;

import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import com.devrenanrodrigues.smartbillingai.intelligence.agent.PaymentIntelligenceAiOutput;
import com.devrenanrodrigues.smartbillingai.intelligence.dto.PaymentIntelligenceReportResponse;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentIntelligenceReport;
import com.devrenanrodrigues.smartbillingai.intelligence.repository.PaymentIntelligenceReportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentIntelligencePersistenceService {

    private final PaymentIntelligenceReportRepository reportRepository;

    public PaymentIntelligencePersistenceService(PaymentIntelligenceReportRepository reportRepository) {
        this.reportRepository = reportRepository;
    }

    @Transactional
    public PaymentIntelligenceReportResponse saveReport(
            PaymentAnalyticsContext context,
            PaymentIntelligenceAiOutput aiOutput
    ) {
        PaymentIntelligenceReport report = new PaymentIntelligenceReport();
        report.setPeriodStart(context.periodStart());
        report.setPeriodEnd(context.periodEnd());
        report.setPaymentMethodFilter(context.appliedPaymentMethodFilter());
        report.setTotalTransactions(context.totalTransactions());
        report.setDecidedTransactions(context.decidedTransactions());
        report.setApprovalRate(context.approvalRate());
        report.setDeclineRate(context.declineRate());
        report.setApprovedVolume(context.approvedVolume());
        report.setHealthStatus(aiOutput.healthStatus());
        report.setExecutiveSummary(aiOutput.executiveSummary());
        report.setKeyFindings(aiOutput.keyFindings());
        report.setDetectedRisks(aiOutput.detectedRisks());
        report.setRecommendations(aiOutput.recommendations());
        report.setMetricsSnapshot(context);

        PaymentIntelligenceReport saved = reportRepository.saveAndFlush(report);
        return PaymentIntelligenceReportResponse.fromEntity(saved);
    }
}
