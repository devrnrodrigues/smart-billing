package com.devrenanrodrigues.smartbillingai.invoice.repository;

import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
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

    @Query("""
            select new com.devrenanrodrigues.smartbillingai.invoice.repository.CustomerInvoiceAggregate(
                count(i),
                coalesce(sum(case when i.status = com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus.PAID then 1L else 0L end), 0L),
                coalesce(sum(case when i.status = com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus.OVERDUE
                                    or (i.status = com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus.PENDING and i.dueDate < :referenceTime)
                                  then 1L else 0L end), 0L)
            )
            from Invoice i
            where i.customer.id = :customerId
            """)
    CustomerInvoiceAggregate summarizeByCustomerId(
            @Param("customerId") UUID customerId,
            @Param("referenceTime") OffsetDateTime referenceTime
    );

    @Query(value = """
            WITH invoice_balances AS (
                SELECT
                    i.id,
                    i.status,
                    i.due_date,
                    GREATEST(
                        i.amount - COALESCE(SUM(CASE WHEN p.status = 'APPROVED' THEN p.amount ELSE 0 END), 0),
                        0
                    ) AS remaining_balance,
                    COALESCE(BOOL_OR(p.status = 'PENDING'), FALSE) AS has_pending_payment,
                    COALESCE(BOOL_OR(p.status = 'DECLINED'), FALSE) AS has_declined_payment
                FROM invoices i
                LEFT JOIN payments p ON p.invoice_id = i.id
                WHERE i.customer_id = :customerId
                GROUP BY i.id, i.status, i.due_date, i.amount
            )
            SELECT
                COUNT(*) AS totalInvoicesCount,
                COALESCE(SUM(CASE WHEN status IN ('PENDING', 'OVERDUE') THEN 1 ELSE 0 END), 0) AS openInvoicesCount,
                COALESCE(SUM(CASE WHEN status = 'OVERDUE' OR (status = 'PENDING' AND due_date < :referenceTime) THEN 1 ELSE 0 END), 0) AS overdueInvoicesCount,
                COALESCE(SUM(CASE WHEN status = 'PAID' THEN 1 ELSE 0 END), 0) AS paidInvoicesCount,
                COALESCE(SUM(CASE WHEN status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelledInvoicesCount,
                COALESCE(SUM(CASE WHEN status IN ('PENDING', 'OVERDUE') THEN remaining_balance ELSE 0 END), 0) AS totalOpenAmount,
                COALESCE(SUM(CASE WHEN status = 'OVERDUE' OR (status = 'PENDING' AND due_date < :referenceTime) THEN remaining_balance ELSE 0 END), 0) AS totalOverdueAmount,
                COALESCE(BOOL_OR(status IN ('PENDING', 'OVERDUE') AND has_pending_payment), FALSE) AS hasPendingPaymentUnderProcessing,
                COALESCE(BOOL_OR(status IN ('PENDING', 'OVERDUE') AND has_declined_payment), FALSE) AS hasRecentDeclinedPayment
            FROM invoice_balances
            """, nativeQuery = true)
    CustomerSupportAccountProjection summarizeAccountForSupport(
            @Param("customerId") UUID customerId,
            @Param("referenceTime") OffsetDateTime referenceTime
    );

    @Query("""
            select i
            from Invoice i
            where i.customer.id = :customerId
              and i.status in (
                  com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus.PENDING,
                  com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus.OVERDUE
              )
            order by case
                when i.status = com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus.OVERDUE
                     or i.dueDate < :referenceTime then 0
                else 1
            end asc,
            i.dueDate asc,
            i.createdAt asc,
            i.id asc
            """)
    List<Invoice> findOpenInvoicesForSupport(
            @Param("customerId") UUID customerId,
            @Param("referenceTime") OffsetDateTime referenceTime,
            Pageable pageable
    );

    @Query("""
            select i
            from Invoice i
            where i.customer.id = :customerId
              and i.status in (
                  com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus.PAID,
                  com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus.CANCELLED
              )
            order by i.dueDate desc, i.createdAt desc, i.id asc
            """)
    List<Invoice> findHistoricalInvoicesForSupport(
            @Param("customerId") UUID customerId,
            Pageable pageable
    );

    @Query(value = """
            SELECT
                i.id AS invoiceId,
                i.customer_id AS customerId,
                i.status AS invoiceStatus,
                i.amount AS invoiceAmount,
                COALESCE(SUM(CASE WHEN p.status = 'APPROVED' THEN p.amount ELSE 0 END), 0) AS approvedPaidAmount,
                COALESCE(SUM(CASE WHEN p.status = 'APPROVED' THEN 1 ELSE 0 END), 0) AS approvedPaymentsCount,
                COALESCE(SUM(CASE WHEN p.status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pendingPaymentsCount,
                COALESCE(SUM(CASE WHEN p.status = 'DECLINED' THEN 1 ELSE 0 END), 0) AS declinedPaymentsCount,
                COALESCE(SUM(CASE WHEN p.status = 'REFUNDED' THEN 1 ELSE 0 END), 0) AS refundedPaymentsCount
            FROM invoices i
            LEFT JOIN payments p ON p.invoice_id = i.id
            GROUP BY i.id, i.customer_id, i.status, i.amount, i.created_at
            ORDER BY i.created_at DESC, i.id ASC
            """, nativeQuery = true)
    List<InvoiceReconciliationProjection> findInvoiceReconciliationSummaries();
}
