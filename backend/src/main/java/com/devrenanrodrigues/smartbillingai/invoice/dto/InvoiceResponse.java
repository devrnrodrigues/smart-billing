package com.devrenanrodrigues.smartbillingai.invoice.dto;

import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record InvoiceResponse(
        UUID id,
        UUID customerId,
        String customerName,
        BigDecimal amount,
        OffsetDateTime dueDate,
        InvoiceStatus status,
        String description,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {

    public static InvoiceResponse fromEntity(Invoice invoice) {
        return new InvoiceResponse(
                invoice.getId(),
                invoice.getCustomer().getId(),
                invoice.getCustomer().getName(),
                invoice.getAmount(),
                invoice.getDueDate(),
                invoice.getStatus(),
                invoice.getDescription(),
                invoice.getCreatedAt(),
                invoice.getUpdatedAt()
        );
    }
}
