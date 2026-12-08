package com.devrenanrodrigues.smartbillingai.support.dto;

import com.devrenanrodrigues.smartbillingai.support.agent.CustomerSupportAiOutput;
import com.devrenanrodrigues.smartbillingai.support.agent.SupportTopic;
import java.util.List;

public record CustomerSupportAnswerResponse(
        SupportTopic topic,
        String answer,
        List<String> referencedInvoiceCodes
) {

    public CustomerSupportAnswerResponse {
        referencedInvoiceCodes = referencedInvoiceCodes != null ? List.copyOf(referencedInvoiceCodes) : List.of();
    }

    public static CustomerSupportAnswerResponse fromAgentOutput(CustomerSupportAiOutput output) {
        return new CustomerSupportAnswerResponse(
                output.topic(),
                output.answer(),
                output.referencedInvoiceCodes()
        );
    }
}
