package com.devrenanrodrigues.smartbillingai.support.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class HmacSupportSessionTokenServiceTest {

    private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef-secret-key";
    private static final String OTHER_SECRET = "fedcba9876543210fedcba9876543210-other-key";
    private static final String ISSUER = "smart-billing-ai";
    private static final Instant FIXED_NOW = Instant.parse("2026-12-08T12:00:00Z");

    private ObjectMapper objectMapper;
    private Clock fixedClock;
    private HmacSupportSessionTokenService tokenService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        tokenService = new HmacSupportSessionTokenService(
                new SupportSecurityProperties(
                        VALID_SECRET,
                        Duration.ofMinutes(15),
                        Duration.ofMinutes(60),
                        ISSUER,
                        "operator-key"
                ),
                objectMapper,
                fixedClock
        );
    }

    @Test
    void shouldIssueAndVerifyValidSupportSessionToken() {
        UUID customerId = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");

        IssuedSupportSessionToken issued = tokenService.issueToken(customerId);
        AuthenticatedCustomerPrincipal principal = tokenService.verifyToken(issued.accessToken());

        assertThat(issued.issuedAt()).isEqualTo(FIXED_NOW);
        assertThat(issued.expiresAt()).isEqualTo(FIXED_NOW.plus(Duration.ofMinutes(15)));
        assertThat(principal.customerId()).isEqualTo(customerId);
        assertThat(principal.issuedAt()).isEqualTo(FIXED_NOW);
        assertThat(principal.expiresAt()).isEqualTo(FIXED_NOW.plus(Duration.ofMinutes(15)));
    }

    @Test
    void shouldRejectNullCustomerIdWhenIssuingToken() {
        assertThatThrownBy(() -> tokenService.issueToken(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O identificador do cliente é obrigatório.");
    }

    @Test
    void shouldFailClosedWhenSecretIsMissingBlankOrShorterThan32Bytes() {
        UUID customerId = UUID.randomUUID();

        HmacSupportSessionTokenService nullSecretService = createServiceWithProperties(
                new SupportSecurityProperties(null, Duration.ofMinutes(15), Duration.ofMinutes(60), ISSUER, "op")
        );
        HmacSupportSessionTokenService blankSecretService = createServiceWithProperties(
                new SupportSecurityProperties("   ", Duration.ofMinutes(15), Duration.ofMinutes(60), ISSUER, "op")
        );
        HmacSupportSessionTokenService shortSecretService = createServiceWithProperties(
                new SupportSecurityProperties("1234567890123456789012345678901", Duration.ofMinutes(15), Duration.ofMinutes(60), ISSUER, "op")
        );

        assertThatThrownBy(() -> nullSecretService.issueToken(customerId))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> blankSecretService.verifyToken("a.b"))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> shortSecretService.issueToken(customerId))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> shortSecretService.verifyToken("a.b"))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
    }

    @Test
    void shouldFailClosedWhenTtlExceedsMaxTtlOrIssuerIsMissing() {
        UUID customerId = UUID.randomUUID();

        HmacSupportSessionTokenService excessiveTtlService = createServiceWithProperties(
                new SupportSecurityProperties(VALID_SECRET, Duration.ofMinutes(61), Duration.ofMinutes(60), ISSUER, "op")
        );
        HmacSupportSessionTokenService zeroMaxTtlService = createServiceWithProperties(
                new SupportSecurityProperties(VALID_SECRET, Duration.ofMinutes(15), Duration.ZERO, ISSUER, "op")
        );
        HmacSupportSessionTokenService blankIssuerService = createServiceWithProperties(
                new SupportSecurityProperties(VALID_SECRET, Duration.ofMinutes(15), Duration.ofMinutes(60), " ", "op")
        );

        assertThatThrownBy(() -> excessiveTtlService.issueToken(customerId))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> zeroMaxTtlService.verifyToken("a.b"))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> blankIssuerService.issueToken(customerId))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
    }

    @Test
    void shouldRejectNullBlankOrStructurallyInvalidTokens() {
        assertThatThrownBy(() -> tokenService.verifyToken(null))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken("   "))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken("nodotstoken"))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(".missingleading"))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken("missingtrailing."))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken("three.parts.token"))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken("invalid_payload.$$$bad_base64$$$"))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
    }

    @Test
    void shouldRejectTamperedPayloadTamperedSignatureOrTokenSignedWithDifferentSecret() throws Exception {
        UUID customerA = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID customerB = UUID.fromString("22222222-2222-2222-2222-222222222222");

        IssuedSupportSessionToken issuedForA = tokenService.issueToken(customerA);
        String[] parts = issuedForA.accessToken().split("\\.");

        String forgedPayloadJson = """
                {"sub":"%s","iat":%d,"exp":%d,"iss":"%s","purpose":"CUSTOMER_SUPPORT_SESSION"}
                """.formatted(
                customerB,
                FIXED_NOW.getEpochSecond(),
                FIXED_NOW.plusSeconds(900).getEpochSecond(),
                ISSUER
        ).trim();
        String forgedEncodedPayload = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(forgedPayloadJson.getBytes(StandardCharsets.UTF_8));

        String tamperedPayloadToken = forgedEncodedPayload + "." + parts[1];
        String tamperedSignatureToken = parts[0] + "." + parts[1].substring(0, parts[1].length() - 2) + "AA";
        String wrongSecretToken = signRawJsonPayload(forgedPayloadJson, OTHER_SECRET);

        assertThatThrownBy(() -> tokenService.verifyToken(tamperedPayloadToken))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(tamperedSignatureToken))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(wrongSecretToken))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
    }

    @Test
    void shouldRejectExpiredTokenFutureIatInvalidLifetimeAndExcessiveMaxTtl() throws Exception {
        UUID customerId = UUID.randomUUID();
        long now = FIXED_NOW.getEpochSecond();

        String expiredToken = signClaims(customerId.toString(), now - 900, now, ISSUER, "CUSTOMER_SUPPORT_SESSION");
        String futureIatToken = signClaims(customerId.toString(), now + 31, now + 900, ISSUER, "CUSTOMER_SUPPORT_SESSION");
        String expBeforeIatToken = signClaims(customerId.toString(), now, now - 10, ISSUER, "CUSTOMER_SUPPORT_SESSION");
        String exceedsMaxTtlToken = signClaims(customerId.toString(), now, now + 3601, ISSUER, "CUSTOMER_SUPPORT_SESSION");

        assertThatThrownBy(() -> tokenService.verifyToken(expiredToken))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(futureIatToken))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(expBeforeIatToken))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(exceedsMaxTtlToken))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
    }

    @Test
    void shouldAcceptIatWithinAllowedClockSkewWindow() throws Exception {
        UUID customerId = UUID.randomUUID();
        long now = FIXED_NOW.getEpochSecond();

        String withinSkewToken = signClaims(
                customerId.toString(),
                now + 30,
                now + 900,
                ISSUER,
                "CUSTOMER_SUPPORT_SESSION"
        );

        AuthenticatedCustomerPrincipal principal = tokenService.verifyToken(withinSkewToken);
        assertThat(principal.customerId()).isEqualTo(customerId);
    }

    @Test
    void shouldRejectWrongIssuerWrongPurposeInvalidUuidExtraFieldsMissingFieldsAndMalformedJson() throws Exception {
        UUID customerId = UUID.randomUUID();
        long now = FIXED_NOW.getEpochSecond();
        long exp = now + 900;

        String wrongIssuerToken = signClaims(customerId.toString(), now, exp, "other-issuer", "CUSTOMER_SUPPORT_SESSION");
        String wrongPurposeToken = signClaims(customerId.toString(), now, exp, ISSUER, "PASSWORD_RESET");
        String invalidUuidToken = signClaims("not-a-uuid", now, exp, ISSUER, "CUSTOMER_SUPPORT_SESSION");

        String extraFieldJson = """
                {"sub":"%s","iat":%d,"exp":%d,"iss":"%s","purpose":"CUSTOMER_SUPPORT_SESSION","role":"ADMIN"}
                """.formatted(customerId, now, exp, ISSUER).trim();
        String missingFieldJson = """
                {"sub":"%s","iat":%d,"exp":%d,"iss":"%s"}
                """.formatted(customerId, now, exp, ISSUER).trim();
        String stringTimestampJson = """
                {"sub":"%s","iat":"%d","exp":%d,"iss":"%s","purpose":"CUSTOMER_SUPPORT_SESSION"}
                """.formatted(customerId, now, exp, ISSUER).trim();
        String malformedJson = "{malformed-json}";
        String trailingJson = """
                {"sub":"%s","iat":%d,"exp":%d,"iss":"%s","purpose":"CUSTOMER_SUPPORT_SESSION"}{"extra":true}
                """.formatted(customerId, now, exp, ISSUER).trim();

        assertThatThrownBy(() -> tokenService.verifyToken(wrongIssuerToken))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(wrongPurposeToken))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(invalidUuidToken))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(signRawJsonPayload(extraFieldJson, VALID_SECRET)))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(signRawJsonPayload(missingFieldJson, VALID_SECRET)))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(signRawJsonPayload(stringTimestampJson, VALID_SECRET)))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(signRawJsonPayload(malformedJson, VALID_SECRET)))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
        assertThatThrownBy(() -> tokenService.verifyToken(signRawJsonPayload(trailingJson, VALID_SECRET)))
                .isInstanceOf(UnauthorizedSupportAccessException.class);
    }

    private HmacSupportSessionTokenService createServiceWithProperties(SupportSecurityProperties properties) {
        return new HmacSupportSessionTokenService(properties, objectMapper, fixedClock);
    }

    private String signClaims(String sub, long iat, long exp, String issuer, String purpose) throws Exception {
        String json = """
                {"sub":"%s","iat":%d,"exp":%d,"iss":"%s","purpose":"%s"}
                """.formatted(sub, iat, exp, issuer, purpose).trim();
        return signRawJsonPayload(json, VALID_SECRET);
    }

    private String signRawJsonPayload(String jsonPayload, String secret) throws Exception {
        String encodedPayload = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(jsonPayload.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] signature = mac.doFinal(encodedPayload.getBytes(StandardCharsets.US_ASCII));
        String encodedSignature = Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
        return encodedPayload + "." + encodedSignature;
    }
}
