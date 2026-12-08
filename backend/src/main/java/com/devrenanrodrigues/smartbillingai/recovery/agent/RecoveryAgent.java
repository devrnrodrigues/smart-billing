package com.devrenanrodrigues.smartbillingai.recovery.agent;

import com.devrenanrodrigues.smartbillingai.ai.client.GeminiClient;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiCompletionResult;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiPromptRequest;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentOutput;
import com.devrenanrodrigues.smartbillingai.ai.tool.BillingContextTool;
import com.devrenanrodrigues.smartbillingai.ai.tool.OverdueInvoiceContext;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class RecoveryAgent {

    private final BillingContextTool billingContextTool;
    private final RecoveryPromptBuilder recoveryPromptBuilder;
    private final GeminiClient geminiClient;
    private final RecoveryResponseValidator recoveryResponseValidator;

    public RecoveryAgent(
            BillingContextTool billingContextTool,
            RecoveryPromptBuilder recoveryPromptBuilder,
            GeminiClient geminiClient,
            RecoveryResponseValidator recoveryResponseValidator
    ) {
        this.billingContextTool = billingContextTool;
        this.recoveryPromptBuilder = recoveryPromptBuilder;
        this.geminiClient = geminiClient;
        this.recoveryResponseValidator = recoveryResponseValidator;
    }

    public RecoveryAiOutput analyze(UUID invoiceId) {
        return execute(invoiceId).output();
    }

    public AiAgentOutput<RecoveryAiOutput> execute(UUID invoiceId) {
        OverdueInvoiceContext context = billingContextTool.getOverdueInvoiceContext(invoiceId);
        GeminiPromptRequest promptRequest = recoveryPromptBuilder.build(context);
        GeminiCompletionResult completion = geminiClient.generateStructuredContent(promptRequest);

        try {
            RecoveryAiOutput output = recoveryResponseValidator.parseAndValidate(completion.rawContent());
            return new AiAgentOutput<>(
                    output,
                    completion.model(),
                    completion.promptTokens(),
                    completion.outputTokens(),
                    completion.totalTokens()
            );
        } catch (AiResponseValidationException exception) {
            throw new AiResponseValidationException(
                    exception.getMessage(),
                    exception.getCause(),
                    completion.model(),
                    completion.promptTokens(),
                    completion.outputTokens(),
                    completion.totalTokens()
            );
        }
    }
}
