package com.devrenanrodrigues.smartbillingai.ai.tool;

import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.repository.CustomerInvoiceAggregate;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.payment.entity.Payment;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.repository.CustomerPaymentAggregate;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Transactional(readOnly = true)
public class BillingContextTool {

    private static final String INVOICE_NOT_FOUND_MESSAGE = "Fatura não encontrada.";
    private static final String CUSTOMER_NOT_FOUND_MESSAGE = "Cliente não encontrado.";
    private static final Sort PAYMENT_ATTEMPT_SORT = Sort.by(Sort.Direction.DESC, "transactionDate");

    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final CustomerRepository customerRepository;
    private final Clock clock;

    @Autowired
    public BillingContextTool(
            InvoiceRepository invoiceRepository,
            PaymentRepository paymentRepository,
            CustomerRepository customerRepository
    ) {
        this(invoiceRepository, paymentRepository, customerRepository, Clock.systemDefaultZone());
    }

    BillingContextTool(
            InvoiceRepository invoiceRepository,
            PaymentRepository paymentRepository,
            CustomerRepository customerRepository,
            Clock clock
    ) {
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.customerRepository = customerRepository;
        this.clock = clock;
    }

    public OverdueInvoiceContext getOverdueInvoiceContext(UUID invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException(INVOICE_NOT_FOUND_MESSAGE));

        Customer customer = invoice.getCustomer();
        OffsetDateTime now = OffsetDateTime.now(clock);

        List<Payment> invoicePayments = paymentRepository.findByInvoiceId(invoiceId, PAYMENT_ATTEMPT_SORT);
        BigDecimal approvedAmount = calculateApprovedAmount(invoicePayments);
        BigDecimal remainingBalance = calculateRemainingBalance(invoice.getAmount(), approvedAmount);
        long declinedAttemptsCount = countPaymentsByStatus(invoicePayments, PaymentStatus.DECLINED);
        long daysOverdue = calculateDaysOverdue(invoice.getDueDate(), now);

        List<PaymentAttemptSummary> paymentAttempts = invoicePayments.stream()
                .map(PaymentAttemptSummary::fromEntity)
                .toList();

        CustomerPaymentHistorySummary customerHistory = summarizeCustomerHistory(customer.getId(), now);

        return new OverdueInvoiceContext(
                invoice.getId(),
                customer.getId(),
                customer.getName(),
                invoice.getAmount(),
                approvedAmount,
                remainingBalance,
                invoice.getDueDate(),
                daysOverdue,
                invoice.getStatus(),
                invoice.getDescription(),
                declinedAttemptsCount,
                paymentAttempts,
                customerHistory
        );
    }

    public List<PaymentAttemptSummary> getInvoicePaymentAttempts(UUID invoiceId) {
        if (!invoiceRepository.existsById(invoiceId)) {
            throw new ResourceNotFoundException(INVOICE_NOT_FOUND_MESSAGE);
        }

        return paymentRepository.findByInvoiceId(invoiceId, PAYMENT_ATTEMPT_SORT)
                .stream()
                .map(PaymentAttemptSummary::fromEntity)
                .toList();
    }

    public CustomerPaymentHistorySummary getCustomerPaymentHistory(UUID customerId) {
        if (!customerRepository.existsById(customerId)) {
            throw new ResourceNotFoundException(CUSTOMER_NOT_FOUND_MESSAGE);
        }

        return summarizeCustomerHistory(customerId, OffsetDateTime.now(clock));
    }

    private CustomerPaymentHistorySummary summarizeCustomerHistory(UUID customerId, OffsetDateTime referenceTime) {
        CustomerInvoiceAggregate invoiceAggregate = invoiceRepository.summarizeByCustomerId(customerId, referenceTime);
        CustomerPaymentAggregate paymentAggregate = paymentRepository.summarizeByCustomerId(customerId);

        long totalInvoices = invoiceAggregate != null ? invoiceAggregate.totalInvoices() : 0L;
        long paidInvoices = invoiceAggregate != null ? invoiceAggregate.paidInvoices() : 0L;
        long overdueInvoices = invoiceAggregate != null ? invoiceAggregate.overdueInvoices() : 0L;

        long totalAttempts = paymentAggregate != null ? paymentAggregate.totalAttempts() : 0L;
        long approvedPayments = paymentAggregate != null ? paymentAggregate.approvedPayments() : 0L;
        long declinedPayments = paymentAggregate != null ? paymentAggregate.declinedPayments() : 0L;
        BigDecimal totalApprovedAmount = paymentAggregate != null ? paymentAggregate.totalApprovedAmount() : BigDecimal.ZERO;

        return new CustomerPaymentHistorySummary(
                totalInvoices,
                paidInvoices,
                overdueInvoices,
                totalAttempts,
                approvedPayments,
                declinedPayments,
                totalApprovedAmount
        );
    }

    private BigDecimal calculateApprovedAmount(List<Payment> payments) {
        return payments.stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.APPROVED)
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal calculateRemainingBalance(BigDecimal invoiceAmount, BigDecimal approvedAmount) {
        return invoiceAmount.subtract(approvedAmount).max(BigDecimal.ZERO);
    }

    private long countPaymentsByStatus(List<Payment> payments, PaymentStatus status) {
        return payments.stream()
                .filter(payment -> payment.getStatus() == status)
                .count();
    }

    private long calculateDaysOverdue(OffsetDateTime dueDate, OffsetDateTime now) {
        if (!dueDate.isBefore(now)) {
            return 0L;
        }
        return ChronoUnit.DAYS.between(dueDate, now);
    }
}
