package com.devrenanrodrigues.smartbillingai.reconciliation.agent;

import com.devrenanrodrigues.smartbillingai.ai.client.GeminiClient;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiCompletionResult;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiPromptRequest;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentOutput;
import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContext;
import org.springframework.stereotype.Component;

@Component
public class ReconciliationAgent {

    private final ReconciliationPromptBuilder promptBuilder;
    private final GeminiClient geminiClient;
    private final ReconciliationResponseValidator responseValidator;

    public ReconciliationAgent(
            ReconciliationPromptBuilder promptBuilder,
            GeminiClient geminiClient,
            ReconciliationResponseValidator responseValidator
    ) {
        this.promptBuilder = promptBuilder;
        this.geminiClient = geminiClient;
        this.responseValidator = responseValidator;
    }

    public AiAgentOutput<ReconciliationAiOutput> execute(ReconciliationContext context) {
        if (context == null) {
            throw new IllegalArgumentException("O contexto de conciliação financeira é obrigatório.");
        }

        GeminiPromptRequest promptRequest = promptBuilder.build(context);
        GeminiCompletionResult completion = geminiClient.generateStructuredContent(promptRequest);

        try {
            ReconciliationAiOutput output = responseValidator.parseAndValidate(completion.rawContent());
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
