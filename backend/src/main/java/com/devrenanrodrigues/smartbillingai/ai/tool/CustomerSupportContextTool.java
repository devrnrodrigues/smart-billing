package com.devrenanrodrigues.smartbillingai.ai.tool;

import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.CustomerSupportAccountProjection;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.repository.InvoicePaymentSummaryProjection;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import com.devrenanrodrigues.smartbillingai.payment.repository.SupportPaymentAttemptProjection;
import com.devrenanrodrigues.smartbillingai.support.security.AuthenticatedCustomerPrincipal;
import com.devrenanrodrigues.smartbillingai.support.security.UnauthorizedSupportAccessException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Transactional(readOnly = true)
public class CustomerSupportContextTool {

    public static final int MAX_OPEN_INVOICES = 15;
    public static final int MAX_HISTORICAL_INVOICES = 5;
    public static final int MAX_PAYMENTS_PER_INVOICE = 5;
    public static final int MAX_TOTAL_PAYMENTS = 40;

    private static final int SCALE = 2;
    private static final BigDecimal ZERO_SCALED = BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP);
    private static final String UNAUTHORIZED_PRINCIPAL_MESSAGE = "Identidade autenticada do cliente é obrigatória.";
    private static final String CUSTOMER_NOT_FOUND_MESSAGE = "Cliente não encontrado.";

    private final CustomerRepository customerRepository;
    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final InvoicePublicCodeGenerator codeGenerator;
    private final Clock clock;

    @Autowired
    public CustomerSupportContextTool(
            CustomerRepository customerRepository,
            InvoiceRepository invoiceRepository,
            PaymentRepository paymentRepository,
            InvoicePublicCodeGenerator codeGenerator
    ) {
        this(
                customerRepository,
                invoiceRepository,
                paymentRepository,
                codeGenerator,
                Clock.systemDefaultZone()
        );
    }

    CustomerSupportContextTool(
            CustomerRepository customerRepository,
            InvoiceRepository invoiceRepository,
            PaymentRepository paymentRepository,
            InvoicePublicCodeGenerator codeGenerator,
            Clock clock
    ) {
        this.customerRepository = customerRepository;
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.codeGenerator = codeGenerator;
        this.clock = clock;
    }

    public CustomerSupportContext getCustomerSupportContext(AuthenticatedCustomerPrincipal principal) {
        if (principal == null || principal.customerId() == null) {
            throw new UnauthorizedSupportAccessException(UNAUTHORIZED_PRINCIPAL_MESSAGE);
        }
        return loadContextForAuthenticatedCustomer(principal.customerId());
    }

    private CustomerSupportContext loadContextForAuthenticatedCustomer(UUID customerId) {
        if (!customerRepository.existsById(customerId)) {
            throw new ResourceNotFoundException(CUSTOMER_NOT_FOUND_MESSAGE);
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        CustomerAccountSummary accountSummary = buildAccountSummary(customerId, now);

        if (accountSummary.totalInvoicesCount() == 0L) {
            return new CustomerSupportContext(accountSummary, List.of(), false, false);
        }

        List<Invoice> openInvoices = accountSummary.openInvoicesCount() > 0L
                ? invoiceRepository.findOpenInvoicesForSupport(
                        customerId,
                        now,
                        PageRequest.of(0, MAX_OPEN_INVOICES)
                )
                : List.of();

        long historicalCount = accountSummary.paidInvoicesCount() + accountSummary.cancelledInvoicesCount();
        List<Invoice> historicalInvoices = historicalCount > 0L
                ? invoiceRepository.findHistoricalInvoicesForSupport(
                        customerId,
                        PageRequest.of(0, MAX_HISTORICAL_INVOICES)
                )
                : List.of();

        List<Invoice> selectedInvoices = new ArrayList<>(openInvoices.size() + historicalInvoices.size());
        selectedInvoices.addAll(openInvoices);
        selectedInvoices.addAll(historicalInvoices);

        boolean invoicesTruncated = accountSummary.openInvoicesCount() > MAX_OPEN_INVOICES
                || historicalCount > MAX_HISTORICAL_INVOICES;

        if (selectedInvoices.isEmpty()) {
            return new CustomerSupportContext(accountSummary, List.of(), invoicesTruncated, false);
        }

        List<UUID> selectedInvoiceIds = selectedInvoices.stream()
                .map(Invoice::getId)
                .toList();

        Map<UUID, String> publicCodes = codeGenerator.generateCollisionFreeCodes(customerId, selectedInvoiceIds);

        Map<UUID, InvoicePaymentSummaryProjection> paymentSummariesByInvoice = indexPaymentSummaries(
                paymentRepository.summarizeByInvoiceIdsForCustomer(customerId, selectedInvoiceIds)
        );
        Map<UUID, List<SupportPaymentSnapshot>> recentAttemptsByInvoice = groupRecentAttempts(
                paymentRepository.findRecentByInvoiceIdsForCustomer(
                        customerId,
                        selectedInvoiceIds,
                        MAX_PAYMENTS_PER_INVOICE
                )
        );

        int remainingGlobalPaymentBudget = MAX_TOTAL_PAYMENTS;
        boolean paymentsTruncated = false;
        List<SupportInvoiceSnapshot> invoiceSnapshots = new ArrayList<>(selectedInvoices.size());

        for (Invoice invoice : selectedInvoices) {
            UUID invoiceId = invoice.getId();
            InvoicePaymentSummaryProjection paymentSummary = paymentSummariesByInvoice.get(invoiceId);
            long totalAttemptsForInvoice = paymentSummary != null ? paymentSummary.getTotalAttemptsCount() : 0L;
            BigDecimal approvedPaidAmount = paymentSummary != null
                    ? scale(paymentSummary.getApprovedAmount())
                    : ZERO_SCALED;

            List<SupportPaymentSnapshot> invoiceRecentAttempts =
                    recentAttemptsByInvoice.getOrDefault(invoiceId, List.of());

            int allowedForThisInvoice = Math.min(invoiceRecentAttempts.size(), remainingGlobalPaymentBudget);
            List<SupportPaymentSnapshot> includedAttempts = allowedForThisInvoice > 0
                    ? invoiceRecentAttempts.subList(0, allowedForThisInvoice)
                    : List.of();
            remainingGlobalPaymentBudget -= includedAttempts.size();

            boolean hasMoreAttemptsForInvoice = totalAttemptsForInvoice > includedAttempts.size();
            if (hasMoreAttemptsForInvoice) {
                paymentsTruncated = true;
            }

            SupportInvoiceEffectiveStatus effectiveStatus = resolveEffectiveStatus(invoice, now);
            BigDecimal originalAmount = scale(invoice.getAmount());
            BigDecimal remainingBalance = calculateRemainingBalance(originalAmount, approvedPaidAmount, effectiveStatus);
            long daysOverdue = calculateDaysOverdue(invoice.getDueDate(), now, effectiveStatus);

            invoiceSnapshots.add(new SupportInvoiceSnapshot(
                    publicCodes.get(invoiceId),
                    originalAmount,
                    approvedPaidAmount,
                    remainingBalance,
                    invoice.getDueDate(),
                    effectiveStatus,
                    daysOverdue,
                    invoice.getDescription(),
                    includedAttempts,
                    hasMoreAttemptsForInvoice
            ));
        }

        return new CustomerSupportContext(
                accountSummary,
                invoiceSnapshots,
                invoicesTruncated,
                paymentsTruncated
        );
    }

    private CustomerAccountSummary buildAccountSummary(UUID customerId, OffsetDateTime now) {
        CustomerSupportAccountProjection projection = invoiceRepository.summarizeAccountForSupport(customerId, now);
        if (projection == null) {
            return new CustomerAccountSummary(
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    ZERO_SCALED,
                    ZERO_SCALED,
                    false,
                    false
            );
        }

        return new CustomerAccountSummary(
                projection.getTotalInvoicesCount(),
                projection.getOpenInvoicesCount(),
                projection.getOverdueInvoicesCount(),
                projection.getPaidInvoicesCount(),
                projection.getCancelledInvoicesCount(),
                scale(projection.getTotalOpenAmount()),
                scale(projection.getTotalOverdueAmount()),
                projection.getHasPendingPaymentUnderProcessing(),
                projection.getHasRecentDeclinedPayment()
        );
    }

    private Map<UUID, InvoicePaymentSummaryProjection> indexPaymentSummaries(
            List<InvoicePaymentSummaryProjection> summaries
    ) {
        Map<UUID, InvoicePaymentSummaryProjection> indexed = new HashMap<>();
        if (summaries == null) {
            return indexed;
        }
        for (InvoicePaymentSummaryProjection summary : summaries) {
            indexed.put(summary.getInvoiceId(), summary);
        }
        return indexed;
    }

    private Map<UUID, List<SupportPaymentSnapshot>> groupRecentAttempts(
            List<SupportPaymentAttemptProjection> projections
    ) {
        Map<UUID, List<SupportPaymentSnapshot>> grouped = new HashMap<>();
        if (projections == null) {
            return grouped;
        }
        for (SupportPaymentAttemptProjection projection : projections) {
            SupportPaymentSnapshot snapshot = new SupportPaymentSnapshot(
                    scale(projection.getAmount()),
                    projection.getPaymentMethod(),
                    PaymentStatus.valueOf(projection.getStatus()),
                    projection.getTransactionDate().atOffset(ZoneOffset.UTC)
            );
            grouped.computeIfAbsent(projection.getInvoiceId(), key -> new ArrayList<>()).add(snapshot);
        }
        return grouped;
    }

    private SupportInvoiceEffectiveStatus resolveEffectiveStatus(Invoice invoice, OffsetDateTime now) {
        InvoiceStatus status = invoice.getStatus();
        if (status == InvoiceStatus.PAID) {
            return SupportInvoiceEffectiveStatus.PAID;
        }
        if (status == InvoiceStatus.CANCELLED) {
            return SupportInvoiceEffectiveStatus.CANCELLED;
        }
        if (status == InvoiceStatus.OVERDUE || invoice.getDueDate().isBefore(now)) {
            return SupportInvoiceEffectiveStatus.OVERDUE;
        }
        return SupportInvoiceEffectiveStatus.PENDING_ON_TIME;
    }

    private BigDecimal calculateRemainingBalance(
            BigDecimal originalAmount,
            BigDecimal approvedPaidAmount,
            SupportInvoiceEffectiveStatus effectiveStatus
    ) {
        if (effectiveStatus == SupportInvoiceEffectiveStatus.PAID
                || effectiveStatus == SupportInvoiceEffectiveStatus.CANCELLED) {
            return ZERO_SCALED;
        }
        return originalAmount.subtract(approvedPaidAmount).max(ZERO_SCALED).setScale(SCALE, RoundingMode.HALF_UP);
    }

    private long calculateDaysOverdue(
            OffsetDateTime dueDate,
            OffsetDateTime now,
            SupportInvoiceEffectiveStatus effectiveStatus
    ) {
        if (effectiveStatus != SupportInvoiceEffectiveStatus.OVERDUE || !dueDate.isBefore(now)) {
            return 0L;
        }
        return ChronoUnit.DAYS.between(dueDate, now);
    }

    private BigDecimal scale(BigDecimal value) {
        return value != null ? value.setScale(SCALE, RoundingMode.HALF_UP) : ZERO_SCALED;
    }
}
