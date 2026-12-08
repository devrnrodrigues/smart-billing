package com.devrenanrodrigues.smartbillingai.support.security;

import java.util.UUID;

record SupportSessionClaims(
        UUID sub,
        long iat,
        long exp,
        String iss,
        String purpose
) {
}
