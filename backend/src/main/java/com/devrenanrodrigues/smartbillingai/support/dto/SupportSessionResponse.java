package com.devrenanrodrigues.smartbillingai.support.dto;

import com.devrenanrodrigues.smartbillingai.support.security.IssuedSupportSessionToken;
import java.time.Instant;

public record SupportSessionResponse(
        String accessToken,
        Instant issuedAt,
        Instant expiresAt
) {

    public static SupportSessionResponse fromToken(IssuedSupportSessionToken token) {
        return new SupportSessionResponse(
                token.accessToken(),
                token.issuedAt(),
                token.expiresAt()
        );
    }
}
