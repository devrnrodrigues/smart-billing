package com.devrenanrodrigues.smartbillingai.recovery.service;

import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentExecutionResult;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiOrchestrator;
import com.devrenanrodrigues.smartbillingai.ai.tool.BillingContextTool;
import com.devrenanrodrigues.smartbillingai.ai.tool.OverdueInvoiceContext;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.recovery.agent.RecoveryAiOutput;
import com.devrenanrodrigues.smartbillingai.recovery.dto.RecoveryRecommendationResponse;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RecoveryRecommendation;
import com.devrenanrodrigues.smartbillingai.recovery.repository.RecoveryRecommendationRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecoveryService {

    private static final String INVOICE_NOT_FOUND_MESSAGE = "Fatura não encontrada.";
    private static final String RECOMMENDATION_NOT_FOUND_MESSAGE = "Recomendação de recuperação não encontrada.";
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final BillingContextTool billingContextTool;
    private final RecoveryEligibilityValidator eligibilityValidator;
    private final AiOrchestrator aiOrchestrator;
    private final RecoveryPersistenceService recoveryPersistenceService;
    private final RecoveryRecommendationRepository recoveryRecommendationRepository;
    private final InvoiceRepository invoiceRepository;

    public RecoveryService(
            BillingContextTool billingContextTool,
            RecoveryEligibilityValidator eligibilityValidator,
            AiOrchestrator aiOrchestrator,
            RecoveryPersistenceService recoveryPersistenceService,
            RecoveryRecommendationRepository recoveryRecommendationRepository,
            InvoiceRepository invoiceRepository
    ) {
        this.billingContextTool = billingContextTool;
        this.eligibilityValidator = eligibilityValidator;
        this.aiOrchestrator = aiOrchestrator;
        this.recoveryPersistenceService = recoveryPersistenceService;
        this.recoveryRecommendationRepository = recoveryRecommendationRepository;
        this.invoiceRepository = invoiceRepository;
    }

    public RecoveryRecommendationResponse analyzeInvoice(UUID invoiceId) {
        OverdueInvoiceContext context = billingContextTool.getOverdueInvoiceContext(invoiceId);
        eligibilityValidator.validate(context);

        AiAgentExecutionResult<RecoveryAiOutput> executionResult = aiOrchestrator.executeRecoveryAnalysis(invoiceId);

        return recoveryPersistenceService.saveValidatedRecommendation(invoiceId, executionResult.result());
    }

    @Transactional(readOnly = true)
    public List<RecoveryRecommendationResponse> findAll() {
        return recoveryRecommendationRepository.findAll(DEFAULT_SORT)
                .stream()
                .map(RecoveryRecommendationResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public RecoveryRecommendationResponse findById(UUID id) {
        RecoveryRecommendation recommendation = recoveryRecommendationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(RECOMMENDATION_NOT_FOUND_MESSAGE));
        return RecoveryRecommendationResponse.fromEntity(recommendation);
    }

    @Transactional(readOnly = true)
    public List<RecoveryRecommendationResponse> findByInvoiceId(UUID invoiceId) {
        if (!invoiceRepository.existsById(invoiceId)) {
            throw new ResourceNotFoundException(INVOICE_NOT_FOUND_MESSAGE);
        }

        return recoveryRecommendationRepository.findByInvoiceIdOrderByCreatedAtDesc(invoiceId)
                .stream()
                .map(RecoveryRecommendationResponse::fromEntity)
                .toList();
    }
}
