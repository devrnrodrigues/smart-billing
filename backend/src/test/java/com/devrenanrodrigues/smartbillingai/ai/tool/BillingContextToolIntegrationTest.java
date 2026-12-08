package com.devrenanrodrigues.smartbillingai.ai.tool;

import static org.assertj.core.api.Assertions.assertThat;

import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.payment.entity.Payment;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class BillingContextToolIntegrationTest {

    @Autowired
    private BillingContextTool billingContextTool;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private InvoiceRepository invoiceRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    private final List<UUID> createdPaymentIds = new ArrayList<>();
    private final List<UUID> createdInvoiceIds = new ArrayList<>();
    private final List<UUID> createdCustomerIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestRecords() {
        if (!createdPaymentIds.isEmpty()) {
            paymentRepository.deleteAllById(createdPaymentIds);
            createdPaymentIds.clear();
        }
        if (!createdInvoiceIds.isEmpty()) {
            invoiceRepository.deleteAllById(createdInvoiceIds);
            createdInvoiceIds.clear();
        }
        if (!createdCustomerIds.isEmpty()) {
            customerRepository.deleteAllById(createdCustomerIds);
            createdCustomerIds.clear();
        }
    }

    @Test
    void shouldAggregateOverdueInvoiceContextAndCustomerHistoryFromPostgresql() {
        Customer customer = persistCustomer("Fernanda Costa");

        Invoice paidInvoice = persistInvoice(
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().minusDays(40),
                InvoiceStatus.PAID
        );
        Invoice overdueInvoice = persistInvoice(
                customer,
                new BigDecimal("500.00"),
                OffsetDateTime.now().minusDays(8),
                InvoiceStatus.PENDING
        );

        persistPayment(paidInvoice, new BigDecimal("300.00"), "PIX", PaymentStatus.APPROVED);
        persistPayment(overdueInvoice, new BigDecimal("150.00"), "PIX", PaymentStatus.APPROVED);
        persistPayment(overdueInvoice, new BigDecimal("350.00"), "CREDIT_CARD", PaymentStatus.DECLINED);
        persistPayment(overdueInvoice, new BigDecimal("350.00"), "CREDIT_CARD", PaymentStatus.DECLINED);

        OverdueInvoiceContext context = billingContextTool.getOverdueInvoiceContext(overdueInvoice.getId());

        assertThat(context.invoiceId()).isEqualTo(overdueInvoice.getId());
        assertThat(context.customerName()).isEqualTo("Fernanda Costa");
        assertThat(context.invoiceAmount()).isEqualByComparingTo("500.00");
        assertThat(context.approvedAmount()).isEqualByComparingTo("150.00");
        assertThat(context.remainingBalance()).isEqualByComparingTo("350.00");
        assertThat(context.declinedAttemptsCount()).isEqualTo(2L);
        assertThat(context.daysOverdue()).isGreaterThanOrEqualTo(7L);
        assertThat(context.paymentAttempts()).hasSize(3);

        CustomerPaymentHistorySummary history = context.customerPaymentHistory();
        assertThat(history.totalInvoices()).isEqualTo(2L);
        assertThat(history.paidInvoices()).isEqualTo(1L);
        assertThat(history.overdueInvoices()).isEqualTo(1L);
        assertThat(history.totalPaymentAttempts()).isEqualTo(4L);
        assertThat(history.approvedPayments()).isEqualTo(2L);
        assertThat(history.declinedPayments()).isEqualTo(2L);
        assertThat(history.totalApprovedAmount()).isEqualByComparingTo("450.00");
        assertThat(context.toString()).doesNotContain(customer.getDocumentNumber(), customer.getEmail());
    }

    @Test
    void shouldHandleCustomerWithoutPaymentsInPostgresqlAggregations() {
        Customer customer = persistCustomer("Lucas Pereira");
        Invoice overdueInvoice = persistInvoice(
                customer,
                new BigDecimal("220.00"),
                OffsetDateTime.now().minusDays(4),
                InvoiceStatus.OVERDUE
        );

        OverdueInvoiceContext context = billingContextTool.getOverdueInvoiceContext(overdueInvoice.getId());

        assertThat(context.approvedAmount()).isEqualByComparingTo("0.00");
        assertThat(context.remainingBalance()).isEqualByComparingTo("220.00");
        assertThat(context.declinedAttemptsCount()).isZero();
        assertThat(context.paymentAttempts()).isEmpty();
        assertThat(context.customerPaymentHistory().totalInvoices()).isEqualTo(1L);
        assertThat(context.customerPaymentHistory().overdueInvoices()).isEqualTo(1L);
        assertThat(context.customerPaymentHistory().totalPaymentAttempts()).isZero();
        assertThat(context.customerPaymentHistory().totalApprovedAmount()).isEqualByComparingTo("0.00");
    }

    private Customer persistCustomer(String name) {
        String suffix = UUID.randomUUID().toString();
        Customer customer = new Customer();
        customer.setName(name);
        customer.setEmail("tool-" + suffix + "@empresa.com.br");
        customer.setDocumentNumber(suffix.replace("-", "").substring(0, 14));
        Customer saved = customerRepository.saveAndFlush(customer);
        createdCustomerIds.add(saved.getId());
        return saved;
    }

    private Invoice persistInvoice(
            Customer customer,
            BigDecimal amount,
            OffsetDateTime dueDate,
            InvoiceStatus status
    ) {
        Invoice invoice = new Invoice();
        invoice.setCustomer(customer);
        invoice.setAmount(amount);
        invoice.setDueDate(dueDate);
        invoice.setStatus(status);
        invoice.setDescription("Fatura teste contexto IA");
        Invoice saved = invoiceRepository.saveAndFlush(invoice);
        createdInvoiceIds.add(saved.getId());
        return saved;
    }

    private Payment persistPayment(
            Invoice invoice,
            BigDecimal amount,
            String method,
            PaymentStatus status
    ) {
        Payment payment = new Payment();
        payment.setInvoice(invoice);
        payment.setAmount(amount);
        payment.setPaymentMethod(method);
        payment.setStatus(status);
        payment.setTransactionDate(OffsetDateTime.now());
        Payment saved = paymentRepository.saveAndFlush(payment);
        createdPaymentIds.add(saved.getId());
        return saved;
    }
}
