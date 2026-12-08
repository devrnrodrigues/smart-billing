package com.devrenanrodrigues.smartbillingai.customer.repository;

import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByDocumentNumber(String documentNumber);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, UUID id);

    boolean existsByDocumentNumberAndIdNot(String documentNumber, UUID id);
}
