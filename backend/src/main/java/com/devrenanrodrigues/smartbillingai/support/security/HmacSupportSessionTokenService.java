package com.devrenanrodrigues.smartbillingai.support.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class HmacSupportSessionTokenService {

    public static final String EXPECTED_PURPOSE = "CUSTOMER_SUPPORT_SESSION";
    public static final int MIN_SECRET_BYTES = 32;
    public static final long MAX_CLOCK_SKEW_SECONDS = 30L;

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Set<String> ALLOWED_CLAIM_FIELDS = Set.of("sub", "iat", "exp", "iss", "purpose");
    private static final String INVALID_TOKEN_MESSAGE = "Token de sessão de suporte ausente, inválido ou expirado.";
    private static final String INVALID_CONFIGURATION_MESSAGE = "A autenticação de sessão de suporte não está configurada de forma segura.";

    private final SupportSecurityProperties securityProperties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public HmacSupportSessionTokenService(
            SupportSecurityProperties securityProperties,
            ObjectMapper objectMapper
    ) {
        this(securityProperties, objectMapper, Clock.systemUTC());
    }

    HmacSupportSessionTokenService(
            SupportSecurityProperties securityProperties,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.securityProperties = securityProperties;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public IssuedSupportSessionToken issueToken(UUID customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("O identificador do cliente é obrigatório.");
        }

        byte[] secretBytes = requireValidSecretBytes();
        Duration ttl = requireValidTtlConfiguration();
        String issuer = requireValidIssuer();

        Instant issuedAt = Instant.now(clock);
        long iatSeconds = issuedAt.getEpochSecond();
        long expSeconds = iatSeconds + ttl.toSeconds();
        Instant expiresAt = Instant.ofEpochSecond(expSeconds);

        SupportSessionClaims claims = new SupportSessionClaims(
                customerId,
                iatSeconds,
                expSeconds,
                issuer,
                EXPECTED_PURPOSE
        );

        byte[] payloadBytes = objectMapper.writeValueAsString(claims).getBytes(StandardCharsets.UTF_8);
        String encodedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadBytes);
        byte[] signatureBytes = computeHmac(secretBytes, encodedPayload.getBytes(StandardCharsets.US_ASCII));
        String encodedSignature = Base64.getUrlEncoder().withoutPadding().encodeToString(signatureBytes);

        return new IssuedSupportSessionToken(
                encodedPayload + "." + encodedSignature,
                Instant.ofEpochSecond(iatSeconds),
                expiresAt
        );
    }

    public AuthenticatedCustomerPrincipal verifyToken(String rawToken) {
        byte[] secretBytes = requireValidSecretBytes();
        Duration maxTtl = requireValidMaxTtl();
        String expectedIssuer = requireValidIssuer();

        if (rawToken == null || rawToken.isBlank()) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }

        String trimmed = rawToken.trim();
        int firstDot = trimmed.indexOf('.');
        int lastDot = trimmed.lastIndexOf('.');
        if (firstDot <= 0 || firstDot != lastDot || firstDot == trimmed.length() - 1) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }

        String encodedPayload = trimmed.substring(0, firstDot);
        String encodedSignature = trimmed.substring(firstDot + 1);

        byte[] providedSignature = decodeBase64Url(encodedSignature);
        byte[] expectedSignature = computeHmac(secretBytes, encodedPayload.getBytes(StandardCharsets.US_ASCII));
        if (!MessageDigest.isEqual(expectedSignature, providedSignature)) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }

        byte[] payloadBytes = decodeBase64Url(encodedPayload);
        JsonNode rootNode = parseStrictJsonObject(payloadBytes);
        validateExactClaimFields(rootNode);

        UUID customerId = extractRequiredUuid(rootNode, "sub");
        long iat = extractRequiredLong(rootNode, "iat");
        long exp = extractRequiredLong(rootNode, "exp");
        String issuer = extractRequiredText(rootNode, "iss");
        String purpose = extractRequiredText(rootNode, "purpose");

        if (!expectedIssuer.equals(issuer) || !EXPECTED_PURPOSE.equals(purpose)) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }

        long nowSeconds = Instant.now(clock).getEpochSecond();
        if (iat > nowSeconds + MAX_CLOCK_SKEW_SECONDS) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }
        if (exp <= nowSeconds || exp <= iat) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }
        if ((exp - iat) > maxTtl.toSeconds()) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }

        return new AuthenticatedCustomerPrincipal(
                customerId,
                Instant.ofEpochSecond(iat),
                Instant.ofEpochSecond(exp)
        );
    }

    private byte[] requireValidSecretBytes() {
        String secret = securityProperties.sessionSecret();
        if (secret == null || secret.isBlank()) {
            throw new UnauthorizedSupportAccessException(INVALID_CONFIGURATION_MESSAGE);
        }
        byte[] bytes = secret.trim().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new UnauthorizedSupportAccessException(INVALID_CONFIGURATION_MESSAGE);
        }
        return bytes;
    }

    private Duration requireValidMaxTtl() {
        Duration maxTtl = securityProperties.maxTokenTtl();
        if (maxTtl == null || maxTtl.isZero() || maxTtl.isNegative()) {
            throw new UnauthorizedSupportAccessException(INVALID_CONFIGURATION_MESSAGE);
        }
        return maxTtl;
    }

    private Duration requireValidTtlConfiguration() {
        Duration maxTtl = requireValidMaxTtl();
        Duration ttl = securityProperties.tokenTtl();
        if (ttl == null || ttl.isZero() || ttl.isNegative() || ttl.compareTo(maxTtl) > 0) {
            throw new UnauthorizedSupportAccessException(INVALID_CONFIGURATION_MESSAGE);
        }
        return ttl;
    }

    private String requireValidIssuer() {
        String issuer = securityProperties.tokenIssuer();
        if (issuer == null || issuer.isBlank()) {
            throw new UnauthorizedSupportAccessException(INVALID_CONFIGURATION_MESSAGE);
        }
        return issuer.trim();
    }

    private byte[] decodeBase64Url(String encoded) {
        try {
            return Base64.getUrlDecoder().decode(encoded);
        } catch (IllegalArgumentException exception) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE, exception);
        }
    }

    private byte[] computeHmac(byte[] secretBytes, byte[] data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretBytes, HMAC_ALGORITHM));
            return mac.doFinal(data);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HmacSHA256 unavailable", exception);
        }
    }

    private JsonNode parseStrictJsonObject(byte[] payloadBytes) {
        String json = new String(payloadBytes, StandardCharsets.UTF_8).trim();
        if (!json.startsWith("{") || !json.endsWith("}")) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }
        try (JsonParser parser = objectMapper.createParser(json)) {
            JsonNode node = objectMapper.readTree(parser);
            if (node == null || !node.isObject() || parser.nextToken() != null) {
                throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
            }
            return node;
        } catch (JacksonException exception) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE, exception);
        }
    }

    private void validateExactClaimFields(JsonNode rootNode) {
        if (rootNode.size() != ALLOWED_CLAIM_FIELDS.size()) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }
        for (String fieldName : rootNode.propertyNames()) {
            if (!ALLOWED_CLAIM_FIELDS.contains(fieldName)) {
                throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
            }
        }
    }

    private UUID extractRequiredUuid(JsonNode rootNode, String fieldName) {
        String value = extractRequiredText(rootNode, fieldName);
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE, exception);
        }
    }

    private long extractRequiredLong(JsonNode rootNode, String fieldName) {
        JsonNode node = rootNode.get(fieldName);
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong()) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }
        return node.longValue();
    }

    private String extractRequiredText(JsonNode rootNode, String fieldName) {
        JsonNode node = rootNode.get(fieldName);
        if (node == null || !node.isString()) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }
        String text = node.asString().trim();
        if (text.isBlank()) {
            throw new UnauthorizedSupportAccessException(INVALID_TOKEN_MESSAGE);
        }
        return text;
    }
}
