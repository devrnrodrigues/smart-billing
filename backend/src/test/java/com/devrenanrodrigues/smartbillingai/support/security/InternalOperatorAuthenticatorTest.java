package com.devrenanrodrigues.smartbillingai.support.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class InternalOperatorAuthenticatorTest {

    private static final String VALID_OPERATOR_KEY = "internal-operator-secret-key-2026-prod";
    private static final String VALID_SESSION_SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    void shouldAuthenticateWhenValidOperatorKeyHeaderIsProvided() {
        InternalOperatorAuthenticator authenticator = createAuthenticator(VALID_OPERATOR_KEY);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(InternalOperatorAuthenticator.OPERATOR_API_KEY_HEADER))
                .thenReturn(VALID_OPERATOR_KEY);

        assertThatCode(() -> authenticator.authenticate(request))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldFailClosedWhenConfiguredOperatorKeyIsNull() {
        InternalOperatorAuthenticator authenticator = createAuthenticator(null);

        assertThatThrownBy(() -> authenticator.authenticateApiKey(VALID_OPERATOR_KEY))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Credenciais de operador interno ausentes ou inválidas.");
    }

    @Test
    void shouldFailClosedWhenConfiguredOperatorKeyIsBlank() {
        InternalOperatorAuthenticator authenticator = createAuthenticator("   ");

        assertThatThrownBy(() -> authenticator.authenticateApiKey("   "))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Credenciais de operador interno ausentes ou inválidas.");
    }

    @Test
    void shouldRejectWhenRequestIsNull() {
        InternalOperatorAuthenticator authenticator = createAuthenticator(VALID_OPERATOR_KEY);

        assertThatThrownBy(() -> authenticator.authenticate(null))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Credenciais de operador interno ausentes ou inválidas.");
    }

    @Test
    void shouldRejectWhenHeaderIsMissingOrBlank() {
        InternalOperatorAuthenticator authenticator = createAuthenticator(VALID_OPERATOR_KEY);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(InternalOperatorAuthenticator.OPERATOR_API_KEY_HEADER)).thenReturn(null);

        assertThatThrownBy(() -> authenticator.authenticate(request))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> authenticator.authenticateApiKey("  "))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
    }

    @Test
    void shouldRejectWhenOperatorKeyDoesNotMatch() {
        InternalOperatorAuthenticator authenticator = createAuthenticator(VALID_OPERATOR_KEY);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(InternalOperatorAuthenticator.OPERATOR_API_KEY_HEADER))
                .thenReturn("internal-operator-secret-key-2026-wrong");

        assertThatThrownBy(() -> authenticator.authenticate(request))
                .isInstanceOf(UnauthorizedSupportAccessException.class)
                .hasMessage("Credenciais de operador interno ausentes ou inválidas.");
    }

    private InternalOperatorAuthenticator createAuthenticator(String operatorKey) {
        SupportSecurityProperties properties = new SupportSecurityProperties(
                VALID_SESSION_SECRET,
                Duration.ofMinutes(15),
                Duration.ofMinutes(60),
                "smart-billing-ai",
                operatorKey
        );
        return new InternalOperatorAuthenticator(properties);
    }
}
