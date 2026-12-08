package com.devrenanrodrigues.smartbillingai.support.agent;

import com.devrenanrodrigues.smartbillingai.ai.client.GeminiClient;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiCompletionResult;
import com.devrenanrodrigues.smartbillingai.ai.client.GeminiPromptRequest;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentOutput;
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerSupportContext;
import com.devrenanrodrigues.smartbillingai.ai.tool.CustomerSupportContextTool;
import com.devrenanrodrigues.smartbillingai.support.security.AuthenticatedCustomerPrincipal;
import com.devrenanrodrigues.smartbillingai.support.security.UnauthorizedSupportAccessException;
import org.springframework.stereotype.Component;

@Component
public class CustomerSupportAgent {

    private static final String UNAUTHORIZED_PRINCIPAL_MESSAGE = "Identidade autenticada do cliente é obrigatória.";
    private static final String REQUIRED_QUESTION_MESSAGE = "A pergunta do cliente é obrigatória.";
    private static final String QUESTION_TOO_LONG_MESSAGE =
            "A pergunta do cliente excede o limite de caracteres permitido.";

    private final CustomerSupportContextTool customerSupportContextTool;
    private final CustomerSupportPromptBuilder customerSupportPromptBuilder;
    private final GeminiClient geminiClient;
    private final CustomerSupportResponseValidator customerSupportResponseValidator;

    public CustomerSupportAgent(
            CustomerSupportContextTool customerSupportContextTool,
            CustomerSupportPromptBuilder customerSupportPromptBuilder,
            GeminiClient geminiClient,
            CustomerSupportResponseValidator customerSupportResponseValidator
    ) {
        this.customerSupportContextTool = customerSupportContextTool;
        this.customerSupportPromptBuilder = customerSupportPromptBuilder;
        this.geminiClient = geminiClient;
        this.customerSupportResponseValidator = customerSupportResponseValidator;
    }

    public CustomerSupportAiOutput answer(AuthenticatedCustomerPrincipal principal, String customerQuestion) {
        return execute(principal, customerQuestion).output();
    }

    public AiAgentOutput<CustomerSupportAiOutput> execute(
            AuthenticatedCustomerPrincipal principal,
            String customerQuestion
    ) {
        validateInputs(principal, customerQuestion);

        CustomerSupportContext context = customerSupportContextTool.getCustomerSupportContext(principal);
        GeminiPromptRequest promptRequest = customerSupportPromptBuilder.build(context, customerQuestion);
        GeminiCompletionResult completion = geminiClient.generateStructuredContent(promptRequest);

        try {
            CustomerSupportAiOutput output =
                    customerSupportResponseValidator.parseAndValidate(completion.rawContent(), context);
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

    private void validateInputs(AuthenticatedCustomerPrincipal principal, String customerQuestion) {
        if (principal == null || principal.customerId() == null) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_PRINCIPAL_MESSAGE);
        }
        if (customerQuestion == null || customerQuestion.isBlank()) {
            throw new IllegalArgumentException(REQUIRED_QUESTION_MESSAGE);
        }
        if (customerQuestion.trim().length() > CustomerSupportPromptBuilder.MAX_QUESTION_LENGTH) {
            throw new IllegalArgumentException(QUESTION_TOO_LONG_MESSAGE);
        }
    }
}
