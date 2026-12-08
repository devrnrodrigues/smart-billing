package com.devrenanrodrigues.smartbillingai.customer.dto;

import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import java.time.OffsetDateTime;
import java.util.UUID;

public record CustomerResponse(
        UUID id,
        String name,
        String email,
        String documentNumber,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {

    public static CustomerResponse fromEntity(Customer customer) {
        return new CustomerResponse(
                customer.getId(),
                customer.getName(),
                customer.getEmail(),
                customer.getDocumentNumber(),
                customer.getCreatedAt(),
                customer.getUpdatedAt()
        );
    }
}
