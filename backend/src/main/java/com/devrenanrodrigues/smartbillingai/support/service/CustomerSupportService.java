package com.devrenanrodrigues.smartbillingai.support.service;

import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentExecutionResult;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiOrchestrator;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.support.agent.CustomerSupportAiOutput;
import com.devrenanrodrigues.smartbillingai.support.dto.CreateSupportSessionRequest;
import com.devrenanrodrigues.smartbillingai.support.dto.CustomerSupportAnswerResponse;
import com.devrenanrodrigues.smartbillingai.support.dto.CustomerSupportQuestionRequest;
import com.devrenanrodrigues.smartbillingai.support.dto.SupportSessionResponse;
import com.devrenanrodrigues.smartbillingai.support.security.AuthenticatedCustomerPrincipal;
import com.devrenanrodrigues.smartbillingai.support.security.CustomerIdentityResolver;
import com.devrenanrodrigues.smartbillingai.support.security.HmacSupportSessionTokenService;
import com.devrenanrodrigues.smartbillingai.support.security.InternalOperatorAuthenticator;
import com.devrenanrodrigues.smartbillingai.support.security.IssuedSupportSessionToken;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerSupportService {

    private static final String CUSTOMER_NOT_FOUND_MESSAGE = "Cliente não encontrado.";
    private static final String REQUIRED_CUSTOMER_ID_MESSAGE = "O identificador do cliente é obrigatório.";
    private static final String REQUIRED_QUESTION_MESSAGE = "A pergunta do cliente é obrigatória.";

    private final InternalOperatorAuthenticator internalOperatorAuthenticator;
    private final CustomerRepository customerRepository;
    private final HmacSupportSessionTokenService tokenService;
    private final CustomerIdentityResolver customerIdentityResolver;
    private final AiOrchestrator aiOrchestrator;

    public CustomerSupportService(
            InternalOperatorAuthenticator internalOperatorAuthenticator,
            CustomerRepository customerRepository,
            HmacSupportSessionTokenService tokenService,
            CustomerIdentityResolver customerIdentityResolver,
            AiOrchestrator aiOrchestrator
    ) {
        this.internalOperatorAuthenticator = internalOperatorAuthenticator;
        this.customerRepository = customerRepository;
        this.tokenService = tokenService;
        this.customerIdentityResolver = customerIdentityResolver;
        this.aiOrchestrator = aiOrchestrator;
    }

    @Transactional(readOnly = true)
    public SupportSessionResponse createSession(
            HttpServletRequest httpRequest,
            CreateSupportSessionRequest request
    ) {
        internalOperatorAuthenticator.authenticate(httpRequest);
        if (request == null || request.customerId() == null) {
            throw new IllegalArgumentException(REQUIRED_CUSTOMER_ID_MESSAGE);
        }
        if (!customerRepository.existsById(request.customerId())) {
            throw new ResourceNotFoundException(CUSTOMER_NOT_FOUND_MESSAGE);
        }

        IssuedSupportSessionToken token = tokenService.issueToken(request.customerId());
        return SupportSessionResponse.fromToken(token);
    }

    public CustomerSupportAnswerResponse answerQuestion(
            HttpServletRequest httpRequest,
            CustomerSupportQuestionRequest request
    ) {
        AuthenticatedCustomerPrincipal principal = customerIdentityResolver.resolveCurrentCustomer(httpRequest);
        if (request == null || request.question() == null || request.question().isBlank()) {
            throw new IllegalArgumentException(REQUIRED_QUESTION_MESSAGE);
        }

        AiAgentExecutionResult<CustomerSupportAiOutput> executionResult =
                aiOrchestrator.executeCustomerSupport(principal, request.question());
        return CustomerSupportAnswerResponse.fromAgentOutput(executionResult.result());
    }
}
