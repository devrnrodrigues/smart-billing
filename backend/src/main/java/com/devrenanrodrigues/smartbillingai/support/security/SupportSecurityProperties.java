package com.devrenanrodrigues.smartbillingai.support.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "support.security")
public record SupportSecurityProperties(
        String sessionSecret,
        Duration tokenTtl,
        Duration maxTokenTtl,
        String tokenIssuer,
        String internalOperatorApiKey
) {
}
