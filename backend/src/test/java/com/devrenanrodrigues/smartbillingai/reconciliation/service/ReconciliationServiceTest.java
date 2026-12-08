package com.devrenanrodrigues.smartbillingai.reconciliation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentExecutionResult;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentType;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiOrchestrator;
import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContextTool;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.reconciliation.agent.ReconciliationAiOutput;
import com.devrenanrodrigues.smartbillingai.reconciliation.dto.ReconciliationReportResponse;
import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationReport;
import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationStatus;
import com.devrenanrodrigues.smartbillingai.reconciliation.repository.ReconciliationReportRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class ReconciliationServiceTest {

    @Mock
    private ReconciliationContextTool reconciliationContextTool;

    @Mock
    private AiOrchestrator aiOrchestrator;

    @Mock
    private ReconciliationPersistenceService persistenceService;

    @Mock
    private ReconciliationReportRepository reportRepository;

    private ReconciliationService service;

    @BeforeEach
    void setUp() {
        service = new ReconciliationService(
                reconciliationContextTool,
                aiOrchestrator,
                persistenceService,
                reportRepository
        );
    }

    @Test
    void shouldRunReconciliationAndPersistReport() {
        ReconciliationContext context = buildContext(5L);
        ReconciliationAiOutput aiOutput = new ReconciliationAiOutput(
                ReconciliationStatus.ATTENTION,
                "1 divergência encontrada.",
                List.of("1 fatura com valor pago superior ao faturado."),
                List.of("Verificar pagamentos duplicados.")
        );
        AiAgentExecutionResult<ReconciliationAiOutput> executionResult = new AiAgentExecutionResult<>(
                UUID.randomUUID(),
                AiAgentType.RECONCILIATION_AGENT,
                UUID.randomUUID(),
                aiOutput,
                "gemini-2.5-flash",
                300L,
                250,
                80,
                330
        );
        ReconciliationReportResponse savedResponse = buildResponse(UUID.randomUUID(), context, aiOutput);

        when(reconciliationContextTool.getReconciliationContext()).thenReturn(context);
        when(aiOrchestrator.executeReconciliationAnalysis(any(UUID.class), eq(context)))
                .thenReturn(executionResult);
        when(persistenceService.saveReport(context, aiOutput)).thenReturn(savedResponse);

        ReconciliationReportResponse result = service.runReconciliation();

        assertThat(result).isEqualTo(savedResponse);
        verify(aiOrchestrator).executeReconciliationAnalysis(any(UUID.class), eq(context));
        verify(persistenceService).saveReport(context, aiOutput);
    }

    @Test
    void shouldThrowConflictWhenNoInvoicesExistForReconciliation() {
        when(reconciliationContextTool.getReconciliationContext()).thenReturn(buildContext(0L));

        assertThatThrownBy(() -> service.runReconciliation())
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não há faturas cadastradas para executar a conciliação financeira.");

        verifyNoInteractions(aiOrchestrator, persistenceService);
    }

    @Test
    void shouldListReportsOrderedByCreatedAtDescAndFindById() {
        UUID reportId = UUID.randomUUID();
        ReconciliationReport report = new ReconciliationReport();
        report.setId(reportId);
        report.setTotalInvoices(3L);
        report.setReconciledInvoices(3L);
        report.setDivergentInvoices(0L);
        report.setTotalDivergences(0L);
        report.setTotalBilledAmount(new BigDecimal("300.00"));
        report.setTotalApprovedPaidAmount(new BigDecimal("300.00"));
        report.setOverallStatus(ReconciliationStatus.RECONCILED);
        report.setExecutiveSummary("Todas as faturas conciliadas.");
        report.setKeyFindings(List.of("Sem divergências."));
        report.setRecommendedActions(List.of("Manter monitoramento."));
        report.setReconciliationSnapshot(buildContext(3L));
        report.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));

        when(reportRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))).thenReturn(List.of(report));
        when(reportRepository.findById(reportId)).thenReturn(Optional.of(report));

        List<ReconciliationReportResponse> reports = service.findAll();
        ReconciliationReportResponse found = service.findById(reportId);

        assertThat(reports).hasSize(1);
        assertThat(found.id()).isEqualTo(reportId);
        assertThat(found.overallStatus()).isEqualTo(ReconciliationStatus.RECONCILED);
    }

    @Test
    void shouldThrowResourceNotFoundWhenReportDoesNotExist() {
        UUID missingId = UUID.randomUUID();
        when(reportRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(missingId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Relatório de conciliação financeira não encontrado.");
    }

    private ReconciliationContext buildContext(long totalInvoices) {
        return new ReconciliationContext(
                OffsetDateTime.of(2026, 12, 8, 16, 0, 0, 0, ZoneOffset.UTC),
                totalInvoices,
                totalInvoices > 0 ? totalInvoices - 1 : 0L,
                totalInvoices > 0 ? 1L : 0L,
                totalInvoices > 0 ? 1L : 0L,
                0L,
                totalInvoices > 0 ? 1L : 0L,
                0L,
                0L,
                new BigDecimal("500.00"),
                new BigDecimal("550.00"),
                false,
                List.of()
        );
    }

    private ReconciliationReportResponse buildResponse(
            UUID id,
            ReconciliationContext context,
            ReconciliationAiOutput aiOutput
    ) {
        return new ReconciliationReportResponse(
                id,
                context.totalInvoices(),
                context.reconciledInvoices(),
                context.divergentInvoices(),
                context.totalDivergences(),
                context.totalBilledAmount(),
                context.totalApprovedPaidAmount(),
                aiOutput.overallStatus(),
                aiOutput.executiveSummary(),
                aiOutput.keyFindings(),
                aiOutput.recommendedActions(),
                context,
                OffsetDateTime.now(ZoneOffset.UTC)
        );
    }
}
