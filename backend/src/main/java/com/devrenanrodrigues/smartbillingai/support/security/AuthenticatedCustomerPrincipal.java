package com.devrenanrodrigues.smartbillingai.support.security;

import java.time.Instant;
import java.util.UUID;

public record AuthenticatedCustomerPrincipal(
        UUID customerId,
        Instant issuedAt,
        Instant expiresAt
) {
}
