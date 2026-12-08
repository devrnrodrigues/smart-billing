package com.devrenanrodrigues.smartbillingai.support.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentExecutionResult;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentType;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiOrchestrator;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.support.agent.CustomerSupportAiOutput;
import com.devrenanrodrigues.smartbillingai.support.agent.SupportTopic;
import com.devrenanrodrigues.smartbillingai.support.dto.CreateSupportSessionRequest;
import com.devrenanrodrigues.smartbillingai.support.dto.CustomerSupportAnswerResponse;
import com.devrenanrodrigues.smartbillingai.support.dto.CustomerSupportQuestionRequest;
import com.devrenanrodrigues.smartbillingai.support.dto.SupportSessionResponse;
import com.devrenanrodrigues.smartbillingai.support.security.AuthenticatedCustomerPrincipal;
import com.devrenanrodrigues.smartbillingai.support.security.CustomerIdentityResolver;
import com.devrenanrodrigues.smartbillingai.support.security.HmacSupportSessionTokenService;
import com.devrenanrodrigues.smartbillingai.support.security.InternalOperatorAuthenticator;
import com.devrenanrodrigues.smartbillingai.support.security.IssuedSupportSessionToken;
import com.devrenanrodrigues.smartbillingai.support.security.UnauthorizedSupportAccessException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CustomerSupportServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-08T15:30:00Z");

    @Mock
    private InternalOperatorAuthenticator internalOperatorAuthenticator;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private HmacSupportSessionTokenService tokenService;

    @Mock
    private CustomerIdentityResolver customerIdentityResolver;

    @Mock
    private AiOrchestrator aiOrchestrator;

    @Mock
    private HttpServletRequest httpRequest;

    private CustomerSupportService service;

    @BeforeEach
    void setUp() {
        service = new CustomerSupportService(
                internalOperatorAuthenticator,
                customerRepository,
                tokenService,
                customerIdentityResolver,
                aiOrchestrator
        );
    }

    @Test
    void shouldCreateSupportSessionForExistingCustomerWhenOperatorIsAuthenticated() {
        UUID customerId = UUID.randomUUID();
        IssuedSupportSessionToken issuedToken = new IssuedSupportSessionToken(
                "payload.signature",
                FIXED_INSTANT,
                FIXED_INSTANT.plusSeconds(900)
        );

        when(customerRepository.existsById(customerId)).thenReturn(true);
        when(tokenService.issueToken(customerId)).thenReturn(issuedToken);

        SupportSessionResponse response = service.createSession(
                httpRequest,
                new CreateSupportSessionRequest(customerId)
        );

        assertThat(response.accessToken()).isEqualTo("payload.signature");
        assertThat(response.issuedAt()).isEqualTo(FIXED_INSTANT);
        assertThat(response.expiresAt()).isEqualTo(FIXED_INSTANT.plusSeconds(900));
        verify(internalOperatorAuthenticator).authenticate(httpRequest);
        verify(customerRepository).existsById(customerId);
        verify(tokenService).issueToken(customerId);
    }

    @Test
    void shouldRejectCreateSessionWhenOperatorAuthenticationFails() {
        UUID customerId = UUID.randomUUID();
        doThrow(new UnauthorizedSupportAccessException("Credenciais de operador interno ausentes ou inválidas."))
                .when(internalOperatorAuthenticator)
                .authenticate(httpRequest);

        assertThatThrownBy(() -> service.createSession(httpRequest, new CreateSupportSessionRequest(customerId)))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Credenciais de operador interno ausentes ou inválidas.");

        verifyNoInteractions(customerRepository, tokenService);
    }

    @Test
    void shouldThrowResourceNotFoundWhenCreatingSessionForNonExistentCustomer() {
        UUID customerId = UUID.randomUUID();
        when(customerRepository.existsById(customerId)).thenReturn(false);

        assertThatThrownBy(() -> service.createSession(httpRequest, new CreateSupportSessionRequest(customerId)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Cliente não encontrado.");

        verify(internalOperatorAuthenticator).authenticate(httpRequest);
        verifyNoInteractions(tokenService);
    }

    @Test
    void shouldAnswerQuestionForAuthenticatedCustomerUsingAiOrchestrator() {
        UUID customerId = UUID.randomUUID();
        AuthenticatedCustomerPrincipal principal = new AuthenticatedCustomerPrincipal(
                customerId,
                FIXED_INSTANT,
                FIXED_INSTANT.plusSeconds(900)
        );
        String question = "Quais faturas estão em aberto?";
        CustomerSupportAiOutput agentOutput = new CustomerSupportAiOutput(
                SupportTopic.OPEN_DEBTS,
                "Você possui uma fatura em aberto (INV-ABCD23456789) no valor de R$ 350,00.",
                List.of("INV-ABCD23456789")
        );
        AiAgentExecutionResult<CustomerSupportAiOutput> executionResult = new AiAgentExecutionResult<>(
                UUID.randomUUID(),
                AiAgentType.CUSTOMER_SUPPORT_AGENT,
                customerId,
                agentOutput,
                "gemini-2.5-flash",
                250L,
                200,
                60,
                260
        );

        when(customerIdentityResolver.resolveCurrentCustomer(httpRequest)).thenReturn(principal);
        when(aiOrchestrator.executeCustomerSupport(principal, question)).thenReturn(executionResult);

        CustomerSupportAnswerResponse response = service.answerQuestion(
                httpRequest,
                new CustomerSupportQuestionRequest(question)
        );

        assertThat(response.topic()).isEqualTo(SupportTopic.OPEN_DEBTS);
        assertThat(response.answer()).isEqualTo(agentOutput.answer());
        assertThat(response.referencedInvoiceCodes()).containsExactly("INV-ABCD23456789");
        verify(customerIdentityResolver).resolveCurrentCustomer(httpRequest);
        verify(aiOrchestrator).executeCustomerSupport(principal, question);
    }

    @Test
    void shouldRejectAnswerQuestionWhenBearerAuthenticationFails() {
        when(customerIdentityResolver.resolveCurrentCustomer(httpRequest))
                .thenThrow(new UnauthorizedSupportAccessException("Token de sessão de suporte ausente, inválido ou expirado."));

        assertThatThrownBy(() -> service.answerQuestion(httpRequest, new CustomerSupportQuestionRequest("Qual meu saldo?")))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Token de sessão de suporte ausente, inválido ou expirado.");

        verifyNoInteractions(aiOrchestrator);
    }

    @Test
    void shouldPropagateAiExecutionExceptionFromOrchestrator() {
        AuthenticatedCustomerPrincipal principal = new AuthenticatedCustomerPrincipal(
                UUID.randomUUID(),
                FIXED_INSTANT,
                FIXED_INSTANT.plusSeconds(900)
        );
        String question = "Qual a situação dos meus pagamentos?";

        when(customerIdentityResolver.resolveCurrentCustomer(httpRequest)).thenReturn(principal);
        when(aiOrchestrator.executeCustomerSupport(principal, question))
                .thenThrow(new AiExecutionException(
                        AiErrorType.TIMEOUT,
                        "Tempo limite excedido ao consultar o serviço de inteligência artificial."
                ));

        assertThatThrownBy(() -> service.answerQuestion(httpRequest, new CustomerSupportQuestionRequest(question)))
                .isInstanceOf(AiExecutionException.class)
                .hasMessage("Tempo limite excedido ao consultar o serviço de inteligência artificial.");
    }
}
