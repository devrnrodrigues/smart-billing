package com.devrenanrodrigues.smartbillingai.support.security;

import java.time.Instant;

public record IssuedSupportSessionToken(
        String accessToken,
        Instant issuedAt,
        Instant expiresAt
) {
}
