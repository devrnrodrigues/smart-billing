package com.devrenanrodrigues.smartbillingai.support.security;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.springframework.stereotype.Component;

@Component
public class InternalOperatorAuthenticator {

    public static final String OPERATOR_API_KEY_HEADER = "X-Internal-Api-Key";

    private static final String UNAUTHORIZED_OPERATOR_MESSAGE = "Credenciais de operador interno ausentes ou inválidas.";

    private final SupportSecurityProperties securityProperties;

    public InternalOperatorAuthenticator(SupportSecurityProperties securityProperties) {
        this.securityProperties = securityProperties;
    }

    public void authenticate(HttpServletRequest request) {
        if (request == null) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_OPERATOR_MESSAGE);
        }
        authenticateApiKey(request.getHeader(OPERATOR_API_KEY_HEADER));
    }

    public void authenticateApiKey(String providedApiKey) {
        String configuredKey = securityProperties.internalOperatorApiKey();
        if (configuredKey == null || configuredKey.isBlank()) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_OPERATOR_MESSAGE);
        }
        if (providedApiKey == null || providedApiKey.isBlank()) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_OPERATOR_MESSAGE);
        }

        byte[] expectedDigest = sha256(configuredKey.trim().getBytes(StandardCharsets.UTF_8));
        byte[] providedDigest = sha256(providedApiKey.trim().getBytes(StandardCharsets.UTF_8));
        if (!MessageDigest.isEqual(expectedDigest, providedDigest)) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_OPERATOR_MESSAGE);
        }
    }

    private byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", exception);
        }
    }
}
