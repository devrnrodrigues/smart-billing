package com.devrenanrodrigues.smartbillingai.support.agent;

import java.util.List;

public record CustomerSupportAiOutput(
        SupportTopic topic,
        String answer,
        List<String> referencedInvoiceCodes
) {

    public CustomerSupportAiOutput {
        referencedInvoiceCodes = referencedInvoiceCodes != null ? List.copyOf(referencedInvoiceCodes) : List.of();
    }
}
