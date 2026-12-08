package com.devrenanrodrigues.smartbillingai.support.security;

import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class BearerTokenCustomerIdentityResolver implements CustomerIdentityResolver {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String UNAUTHORIZED_MESSAGE = "Token de sessão de suporte ausente, inválido ou expirado.";

    private final HmacSupportSessionTokenService tokenService;
    private final CustomerRepository customerRepository;

    public BearerTokenCustomerIdentityResolver(
            HmacSupportSessionTokenService tokenService,
            CustomerRepository customerRepository
    ) {
        this.tokenService = tokenService;
        this.customerRepository = customerRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public AuthenticatedCustomerPrincipal resolveCurrentCustomer(HttpServletRequest request) {
        if (request == null) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_MESSAGE);
        }

        String authorizationHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_MESSAGE);
        }

        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isBlank() || token.contains(" ")) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_MESSAGE);
        }

        AuthenticatedCustomerPrincipal principal = tokenService.verifyToken(token);
        if (!customerRepository.existsById(principal.customerId())) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_MESSAGE);
        }
        return principal;
    }
}
