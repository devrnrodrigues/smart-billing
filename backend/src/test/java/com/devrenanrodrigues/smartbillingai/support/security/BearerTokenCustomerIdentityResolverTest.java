package com.devrenanrodrigues.smartbillingai.support.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class BearerTokenCustomerIdentityResolverTest {

    private HmacSupportSessionTokenService tokenService;
    private CustomerRepository customerRepository;
    private BearerTokenCustomerIdentityResolver resolver;

    @BeforeEach
    void setUp() {
        tokenService = mock(HmacSupportSessionTokenService.class);
        customerRepository = mock(CustomerRepository.class);
        resolver = new BearerTokenCustomerIdentityResolver(tokenService, customerRepository);
    }

    @Test
    void shouldResolveAuthenticatedPrincipalWhenBearerTokenIsValidAndCustomerExists() {
        UUID customerId = UUID.randomUUID();
        Instant issuedAt = Instant.parse("2026-12-08T12:00:00Z");
        Instant expiresAt = Instant.parse("2026-12-08T12:15:00Z");
        AuthenticatedCustomerPrincipal expectedPrincipal = new AuthenticatedCustomerPrincipal(
                customerId,
                issuedAt,
                expiresAt
        );
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn("Bearer valid.token");
        when(tokenService.verifyToken("valid.token")).thenReturn(expectedPrincipal);
        when(customerRepository.existsById(customerId)).thenReturn(true);

        AuthenticatedCustomerPrincipal resolved = resolver.resolveCurrentCustomer(request);

        assertThat(resolved).isEqualTo(expectedPrincipal);
    }

    @Test
    void shouldRejectWhenRequestOrAuthorizationHeaderIsMissingOrInvalidFormat() {
        HttpServletRequest missingHeaderRequest = mock(HttpServletRequest.class);
        when(missingHeaderRequest.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn(null);

        HttpServletRequest basicAuthRequest = mock(HttpServletRequest.class);
        when(basicAuthRequest.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn("Basic dXNlcjpwYXNz");

        HttpServletRequest blankBearerRequest = mock(HttpServletRequest.class);
        when(blankBearerRequest.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn("Bearer    ");

        HttpServletRequest tokenWithSpacesRequest = mock(HttpServletRequest.class);
        when(tokenWithSpacesRequest.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn("Bearer part1 part2");

        assertThatThrownBy(() -> resolver.resolveCurrentCustomer(null))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> resolver.resolveCurrentCustomer(missingHeaderRequest))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> resolver.resolveCurrentCustomer(basicAuthRequest))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> resolver.resolveCurrentCustomer(blankBearerRequest))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> resolver.resolveCurrentCustomer(tokenWithSpacesRequest))
                .isInstanceOf(UnauthorizedSupportAccessException.class);

        verifyNoInteractions(tokenService, customerRepository);
    }

    @Test
    void shouldRejectWhenTokenRefersToDeletedOrNonExistentCustomer() {
        UUID deletedCustomerId = UUID.randomUUID();
        AuthenticatedCustomerPrincipal principal = new AuthenticatedCustomerPrincipal(
                deletedCustomerId,
                Instant.parse("2026-12-08T12:00:00Z"),
                Instant.parse("2026-12-08T12:15:00Z")
        );
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(HttpHeaders.AUTHORIZATION)).thenReturn("Bearer valid.token");
        when(tokenService.verifyToken("valid.token")).thenReturn(principal);
        when(customerRepository.existsById(deletedCustomerId)).thenReturn(false);

        assertThatThrownBy(() -> resolver.resolveCurrentCustomer(request))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Token de sessão de suporte ausente, inválido ou expirado.");
    }
}
