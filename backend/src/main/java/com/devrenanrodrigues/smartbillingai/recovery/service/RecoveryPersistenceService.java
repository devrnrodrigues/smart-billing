package com.devrenanrodrigues.smartbillingai.recovery.service;

import com.devrenanrodrigues.smartbillingai.ai.tool.BillingContextTool;
import com.devrenanrodrigues.smartbillingai.ai.tool.OverdueInvoiceContext;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.recovery.agent.RecoveryAiOutput;
import com.devrenanrodrigues.smartbillingai.recovery.dto.RecoveryRecommendationResponse;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RecoveryRecommendation;
import com.devrenanrodrigues.smartbillingai.recovery.repository.RecoveryRecommendationRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecoveryPersistenceService {

    private static final String INVOICE_NOT_FOUND_MESSAGE = "Fatura não encontrada.";

    private final InvoiceRepository invoiceRepository;
    private final BillingContextTool billingContextTool;
    private final RecoveryEligibilityValidator eligibilityValidator;
    private final RecoveryRecommendationRepository recoveryRecommendationRepository;

    public RecoveryPersistenceService(
            InvoiceRepository invoiceRepository,
            BillingContextTool billingContextTool,
            RecoveryEligibilityValidator eligibilityValidator,
            RecoveryRecommendationRepository recoveryRecommendationRepository
    ) {
        this.invoiceRepository = invoiceRepository;
        this.billingContextTool = billingContextTool;
        this.eligibilityValidator = eligibilityValidator;
        this.recoveryRecommendationRepository = recoveryRecommendationRepository;
    }

    @Transactional
    public RecoveryRecommendationResponse saveValidatedRecommendation(UUID invoiceId, RecoveryAiOutput aiOutput) {
        Invoice invoice = invoiceRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException(INVOICE_NOT_FOUND_MESSAGE));

        OverdueInvoiceContext refreshedContext = billingContextTool.getOverdueInvoiceContext(invoiceId);
        eligibilityValidator.validate(refreshedContext);

        RecoveryRecommendation recommendation = new RecoveryRecommendation();
        recommendation.setInvoice(invoice);
        recommendation.setRiskLevel(aiOutput.riskLevel());
        recommendation.setRecommendation(aiOutput.recommendation());
        recommendation.setGeneratedMessage(aiOutput.generatedMessage());

        RecoveryRecommendation saved = recoveryRecommendationRepository.saveAndFlush(recommendation);
        return RecoveryRecommendationResponse.fromEntity(saved);
    }
}
