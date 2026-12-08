package com.devrenanrodrigues.smartbillingai.invoice.repository;

import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    @Override
    @EntityGraph(attributePaths = "customer")
    List<Invoice> findAll(Sort sort);

    @Override
    @EntityGraph(attributePaths = "customer")
    Optional<Invoice> findById(UUID id);

    @EntityGraph(attributePaths = "customer")
    List<Invoice> findByCustomerId(UUID customerId, Sort sort);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id = :id")
    Optional<Invoice> findByIdForUpdate(@Param("id") UUID id);
}
