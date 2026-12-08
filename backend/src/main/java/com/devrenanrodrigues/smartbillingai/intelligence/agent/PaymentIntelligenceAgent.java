package com.devrenanrodrigues.smartbillingai.intelligence.agent;

import com.devrenanrodrigues.smartbillingai.ai.client.GeminiClient;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiCompletionResult;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiPromptRequest;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentOutput;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import org.springframework.stereotype.Component;

@Component
public class PaymentIntelligenceAgent {

    private final PaymentIntelligencePromptBuilder promptBuilder;
    private final GeminiClient geminiClient;
    private final PaymentIntelligenceResponseValidator responseValidator;

    public PaymentIntelligenceAgent(
            PaymentIntelligencePromptBuilder promptBuilder,
            GeminiClient geminiClient,
            PaymentIntelligenceResponseValidator responseValidator
    ) {
        this.promptBuilder = promptBuilder;
        this.geminiClient = geminiClient;
        this.responseValidator = responseValidator;
    }

    public AiAgentOutput<PaymentIntelligenceAiOutput> execute(PaymentAnalyticsContext context) {
        if (context == null) {
            throw new IllegalArgumentException("O contexto analítico de pagamentos é obrigatório.");
        }

        GeminiPromptRequest promptRequest = promptBuilder.build(context);
        GeminiCompletionResult completion = geminiClient.generateStructuredContent(promptRequest);

        try {
            PaymentIntelligenceAiOutput output = responseValidator.parseAndValidate(completion.rawContent());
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
