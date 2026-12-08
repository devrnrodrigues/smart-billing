package com.devrenanrodrigues.smartbillingai.payment.repository;

import com.devrenanrodrigues.smartbillingai.payment.entity.Payment;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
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

    @Query("""
            select new com.devrenanrodrigues.smartbillingai.payment.repository.CustomerPaymentAggregate(
                count(p),
                coalesce(sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.APPROVED then 1L else 0L end), 0L),
                coalesce(sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.DECLINED then 1L else 0L end), 0L),
                sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.APPROVED then p.amount else null end)
            )
            from Payment p
            where p.invoice.customer.id = :customerId
            """)
    CustomerPaymentAggregate summarizeByCustomerId(@Param("customerId") UUID customerId);

    @Query("""
            select new com.devrenanrodrigues.smartbillingai.payment.repository.PaymentPeriodAggregate(
                count(p),
                coalesce(sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.APPROVED then 1L else 0L end), 0L),
                coalesce(sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.DECLINED then 1L else 0L end), 0L),
                coalesce(sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.PENDING then 1L else 0L end), 0L),
                coalesce(sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.REFUNDED then 1L else 0L end), 0L),
                sum(p.amount),
                sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.APPROVED then p.amount else null end),
                sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.DECLINED then p.amount else null end),
                sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.PENDING then p.amount else null end),
                sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.REFUNDED then p.amount else null end)
            )
            from Payment p
            where p.transactionDate >= :periodStart
              and p.transactionDate <= :periodEnd
              and (:paymentMethod is null or upper(trim(p.paymentMethod)) = :paymentMethod)
            """)
    PaymentPeriodAggregate summarizeByPeriod(
            @Param("periodStart") OffsetDateTime periodStart,
            @Param("periodEnd") OffsetDateTime periodEnd,
            @Param("paymentMethod") String paymentMethod
    );

    @Query("""
            select new com.devrenanrodrigues.smartbillingai.payment.repository.PaymentMethodAggregate(
                upper(trim(p.paymentMethod)),
                count(p),
                coalesce(sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.APPROVED then 1L else 0L end), 0L),
                coalesce(sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.DECLINED then 1L else 0L end), 0L),
                coalesce(sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.PENDING then 1L else 0L end), 0L),
                coalesce(sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.REFUNDED then 1L else 0L end), 0L),
                sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.APPROVED then p.amount else null end),
                sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.DECLINED then p.amount else null end),
                sum(p.amount)
            )
            from Payment p
            where p.transactionDate >= :periodStart
              and p.transactionDate <= :periodEnd
              and (:paymentMethod is null or upper(trim(p.paymentMethod)) = :paymentMethod)
            group by upper(trim(p.paymentMethod))
            order by count(p) desc, upper(trim(p.paymentMethod)) asc
            """)
    List<PaymentMethodAggregate> summarizeByPaymentMethodAndPeriod(
            @Param("periodStart") OffsetDateTime periodStart,
            @Param("periodEnd") OffsetDateTime periodEnd,
            @Param("paymentMethod") String paymentMethod
    );

    @Query(value = """
            SELECT
                (date_trunc(:granularity, p.transaction_date AT TIME ZONE 'UTC') AT TIME ZONE 'UTC') AS bucketStart,
                COUNT(p.id) AS totalCount,
                COALESCE(SUM(CASE WHEN p.status = 'APPROVED' THEN 1 ELSE 0 END), 0) AS approvedCount,
                COALESCE(SUM(CASE WHEN p.status = 'DECLINED' THEN 1 ELSE 0 END), 0) AS declinedCount,
                COALESCE(SUM(CASE WHEN p.status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pendingCount,
                COALESCE(SUM(CASE WHEN p.status = 'REFUNDED' THEN 1 ELSE 0 END), 0) AS refundedCount,
                COALESCE(SUM(CASE WHEN p.status = 'APPROVED' THEN p.amount ELSE 0 END), 0) AS approvedVolume,
                COALESCE(SUM(CASE WHEN p.status = 'DECLINED' THEN p.amount ELSE 0 END), 0) AS declinedVolume
            FROM payments p
            WHERE p.transaction_date >= :periodStart
              AND p.transaction_date <= :periodEnd
              AND (CAST(:paymentMethod AS VARCHAR) IS NULL OR UPPER(TRIM(p.payment_method)) = CAST(:paymentMethod AS VARCHAR))
            GROUP BY 1
            ORDER BY 1 ASC
            """, nativeQuery = true)
    List<PaymentTrendAggregateProjection> summarizeTrendByPeriod(
            @Param("periodStart") OffsetDateTime periodStart,
            @Param("periodEnd") OffsetDateTime periodEnd,
            @Param("paymentMethod") String paymentMethod,
            @Param("granularity") String granularity
    );

    @Query(value = """
            SELECT
                COALESCE((
                    SELECT COUNT(*)
                    FROM (
                        SELECT p2.invoice_id
                        FROM payments p2
                        WHERE p2.status = 'DECLINED'
                          AND p2.transaction_date >= :periodStart
                          AND p2.transaction_date <= :periodEnd
                          AND (CAST(:paymentMethod AS VARCHAR) IS NULL OR UPPER(TRIM(p2.payment_method)) = CAST(:paymentMethod AS VARCHAR))
                        GROUP BY p2.invoice_id
                        HAVING COUNT(p2.id) >= 2
                    ) repeated_declines
                ), 0) AS invoicesWithRepeatedDeclinesCount,
                COALESCE(SUM(CASE WHEN p.status = 'DECLINED' AND (i.status = 'OVERDUE' OR i.due_date < p.transaction_date) THEN 1 ELSE 0 END), 0) AS declinesOnOverdueInvoicesCount
            FROM payments p
            JOIN invoices i ON i.id = p.invoice_id
            WHERE p.transaction_date >= :periodStart
              AND p.transaction_date <= :periodEnd
              AND (CAST(:paymentMethod AS VARCHAR) IS NULL OR UPPER(TRIM(p.payment_method)) = CAST(:paymentMethod AS VARCHAR))
            """, nativeQuery = true)
    PaymentFailurePatternProjection summarizeFailurePatternsByPeriod(
            @Param("periodStart") OffsetDateTime periodStart,
            @Param("periodEnd") OffsetDateTime periodEnd,
            @Param("paymentMethod") String paymentMethod
    );

    @Query("""
            select p.invoice.id as invoiceId,
                   count(p) as totalAttemptsCount,
                   sum(case when p.status = com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus.APPROVED then p.amount else null end) as approvedAmount
            from Payment p
            where p.invoice.customer.id = :customerId
              and p.invoice.id in :invoiceIds
            group by p.invoice.id
            """)
    List<InvoicePaymentSummaryProjection> summarizeByInvoiceIdsForCustomer(
            @Param("customerId") UUID customerId,
            @Param("invoiceIds") Collection<UUID> invoiceIds
    );

    @Query(value = """
            SELECT
                ranked.invoice_id AS invoiceId,
                ranked.amount AS amount,
                ranked.payment_method AS paymentMethod,
                ranked.status AS status,
                ranked.transaction_date AS transactionDate
            FROM (
                SELECT
                    p.invoice_id,
                    p.amount,
                    p.payment_method,
                    p.status,
                    p.transaction_date,
                    ROW_NUMBER() OVER (
                        PARTITION BY p.invoice_id
                        ORDER BY p.transaction_date DESC, p.created_at DESC, p.id DESC
                    ) AS row_num
                FROM payments p
                JOIN invoices i ON i.id = p.invoice_id
                WHERE i.customer_id = :customerId
                  AND p.invoice_id IN (:invoiceIds)
            ) ranked
            WHERE ranked.row_num <= :maxPerInvoice
            ORDER BY ranked.invoice_id ASC, ranked.row_num ASC
            """, nativeQuery = true)
    List<SupportPaymentAttemptProjection> findRecentByInvoiceIdsForCustomer(
            @Param("customerId") UUID customerId,
            @Param("invoiceIds") Collection<UUID> invoiceIds,
            @Param("maxPerInvoice") int maxPerInvoice
    );
}
