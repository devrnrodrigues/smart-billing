package com.devrenanrodrigues.smartbillingai.payment.repository;

import com.devrenanrodrigues.smartbillingai.payment.entity.Payment;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    @Override
    @EntityGraph(attributePaths = "invoice")
    List<Payment> findAll(Sort sort);

    @Override
    @EntityGraph(attributePaths = "invoice")
    Optional<Payment> findById(UUID id);

    @EntityGraph(attributePaths = "invoice")
    List<Payment> findByInvoiceId(UUID invoiceId, Sort sort);

    @Query("select p.invoice.id from Payment p where p.id = :id")
    Optional<UUID> findInvoiceIdById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") UUID id);

    @Query("select sum(p.amount) from Payment p where p.invoice.id = :invoiceId and p.status = :status")
    BigDecimal sumAmountByInvoiceIdAndStatus(@Param("invoiceId") UUID invoiceId, @Param("status") PaymentStatus status);

    boolean existsByInvoiceIdAndStatus(UUID invoiceId, PaymentStatus status);
}
