package com.devrenanrodrigues.smartbillingai.ai.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.CustomerInvoiceAggregate;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.payment.entity.Payment;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.repository.CustomerPaymentAggregate;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class BillingContextToolTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-15T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
    private static final Sort EXPECTED_PAYMENT_SORT = Sort.by(Sort.Direction.DESC, "transactionDate");

    @Mock
    private InvoiceRepository invoiceRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private CustomerRepository customerRepository;

    private BillingContextTool billingContextTool;

    @BeforeEach
    void setUp() {
        billingContextTool = new BillingContextTool(
                invoiceRepository,
                paymentRepository,
                customerRepository,
                FIXED_CLOCK
        );
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenInvoiceDoesNotExist() {
        UUID invoiceId = UUID.randomUUID();

        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> billingContextTool.getOverdueInvoiceContext(invoiceId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");
    }

    @Test
    void shouldBuildOverdueInvoiceContextWithApprovedAmountRemainingBalanceAndDeclinedCount() {
        UUID customerId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(customerId, "Maria Oliveira", "maria@empresa.com.br", "12345678901");
        OffsetDateTime dueDate = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(10);
        Invoice invoice = buildInvoice(invoiceId, customer, new BigDecimal("500.00"), dueDate, InvoiceStatus.OVERDUE);

        Payment approvedPayment = buildPayment(invoice, new BigDecimal("200.00"), "PIX", PaymentStatus.APPROVED);
        Payment firstDeclined = buildPayment(invoice, new BigDecimal("300.00"), "CREDIT_CARD", PaymentStatus.DECLINED);
        Payment secondDeclined = buildPayment(invoice, new BigDecimal("300.00"), "CREDIT_CARD", PaymentStatus.DECLINED);

        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByInvoiceId(invoiceId, EXPECTED_PAYMENT_SORT))
                .thenReturn(List.of(secondDeclined, firstDeclined, approvedPayment));
        when(invoiceRepository.summarizeByCustomerId(eq(customerId), any(OffsetDateTime.class)))
                .thenReturn(new CustomerInvoiceAggregate(4L, 2L, 1L));
        when(paymentRepository.summarizeByCustomerId(customerId))
                .thenReturn(new CustomerPaymentAggregate(6L, 3L, 2L, new BigDecimal("1200.00")));

        OverdueInvoiceContext context = billingContextTool.getOverdueInvoiceContext(invoiceId);

        assertThat(context.invoiceId()).isEqualTo(invoiceId);
        assertThat(context.customerId()).isEqualTo(customerId);
        assertThat(context.customerName()).isEqualTo("Maria Oliveira");
        assertThat(context.invoiceAmount()).isEqualByComparingTo("500.00");
        assertThat(context.approvedAmount()).isEqualByComparingTo("200.00");
        assertThat(context.remainingBalance()).isEqualByComparingTo("300.00");
        assertThat(context.dueDate()).isEqualTo(dueDate);
        assertThat(context.daysOverdue()).isEqualTo(10L);
        assertThat(context.invoiceStatus()).isEqualTo(InvoiceStatus.OVERDUE);
        assertThat(context.declinedAttemptsCount()).isEqualTo(2L);
        assertThat(context.paymentAttempts()).hasSize(3);

        CustomerPaymentHistorySummary history = context.customerPaymentHistory();
        assertThat(history.totalInvoices()).isEqualTo(4L);
        assertThat(history.paidInvoices()).isEqualTo(2L);
        assertThat(history.overdueInvoices()).isEqualTo(1L);
        assertThat(history.totalPaymentAttempts()).isEqualTo(6L);
        assertThat(history.approvedPayments()).isEqualTo(3L);
        assertThat(history.declinedPayments()).isEqualTo(2L);
        assertThat(history.totalApprovedAmount()).isEqualByComparingTo("1200.00");
    }

    @Test
    void shouldNotReduceRemainingBalanceForDeclinedPendingOrRefundedPayments() {
        UUID customerId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(customerId, "Carlos Souza", "carlos@empresa.com.br", "98765432100");
        OffsetDateTime dueDate = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(5);
        Invoice invoice = buildInvoice(invoiceId, customer, new BigDecimal("400.00"), dueDate, InvoiceStatus.PENDING);

        Payment declinedPayment = buildPayment(invoice, new BigDecimal("400.00"), "CREDIT_CARD", PaymentStatus.DECLINED);
        Payment pendingPayment = buildPayment(invoice, new BigDecimal("150.00"), "PIX", PaymentStatus.PENDING);
        Payment refundedPayment = buildPayment(invoice, new BigDecimal("100.00"), "BOLETO", PaymentStatus.REFUNDED);

        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByInvoiceId(invoiceId, EXPECTED_PAYMENT_SORT))
                .thenReturn(List.of(declinedPayment, pendingPayment, refundedPayment));
        when(invoiceRepository.summarizeByCustomerId(eq(customerId), any(OffsetDateTime.class)))
                .thenReturn(new CustomerInvoiceAggregate(1L, 0L, 1L));
        when(paymentRepository.summarizeByCustomerId(customerId))
                .thenReturn(new CustomerPaymentAggregate(3L, 0L, 1L, BigDecimal.ZERO));

        OverdueInvoiceContext context = billingContextTool.getOverdueInvoiceContext(invoiceId);

        assertThat(context.approvedAmount()).isEqualByComparingTo("0.00");
        assertThat(context.remainingBalance()).isEqualByComparingTo("400.00");
        assertThat(context.declinedAttemptsCount()).isEqualTo(1L);
    }

    @Test
    void shouldHandleCustomerWithNoPaymentHistory() {
        UUID customerId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(customerId, "Ana Paula", "ana@empresa.com.br", "11122233344");
        OffsetDateTime dueDate = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(3);
        Invoice invoice = buildInvoice(invoiceId, customer, new BigDecimal("250.00"), dueDate, InvoiceStatus.PENDING);

        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByInvoiceId(invoiceId, EXPECTED_PAYMENT_SORT)).thenReturn(List.of());
        when(invoiceRepository.summarizeByCustomerId(eq(customerId), any(OffsetDateTime.class)))
                .thenReturn(new CustomerInvoiceAggregate(1L, 0L, 1L));
        when(paymentRepository.summarizeByCustomerId(customerId))
                .thenReturn(new CustomerPaymentAggregate(0L, 0L, 0L, null));

        OverdueInvoiceContext context = billingContextTool.getOverdueInvoiceContext(invoiceId);

        assertThat(context.approvedAmount()).isEqualByComparingTo("0.00");
        assertThat(context.remainingBalance()).isEqualByComparingTo("250.00");
        assertThat(context.declinedAttemptsCount()).isZero();
        assertThat(context.paymentAttempts()).isEmpty();
        assertThat(context.customerPaymentHistory().totalPaymentAttempts()).isZero();
        assertThat(context.customerPaymentHistory().approvedPayments()).isZero();
        assertThat(context.customerPaymentHistory().declinedPayments()).isZero();
        assertThat(context.customerPaymentHistory().totalApprovedAmount()).isEqualByComparingTo("0.00");
    }

    @Test
    void shouldNotExposeSensitivePersonalInformationInOverdueInvoiceContext() {
        UUID customerId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        String sensitiveDocument = "12345678901";
        String sensitiveEmail = "sigiloso@cliente.com.br";
        Customer customer = buildCustomer(customerId, "João Mendes", sensitiveEmail, sensitiveDocument);
        OffsetDateTime dueDate = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).minusDays(7);
        Invoice invoice = buildInvoice(invoiceId, customer, new BigDecimal("350.00"), dueDate, InvoiceStatus.OVERDUE);

        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByInvoiceId(invoiceId, EXPECTED_PAYMENT_SORT)).thenReturn(List.of());
        when(invoiceRepository.summarizeByCustomerId(eq(customerId), any(OffsetDateTime.class)))
                .thenReturn(new CustomerInvoiceAggregate(1L, 0L, 1L));
        when(paymentRepository.summarizeByCustomerId(customerId))
                .thenReturn(new CustomerPaymentAggregate(0L, 0L, 0L, BigDecimal.ZERO));

        OverdueInvoiceContext context = billingContextTool.getOverdueInvoiceContext(invoiceId);

        List<String> contextFields = Arrays.stream(OverdueInvoiceContext.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
        List<String> historyFields = Arrays.stream(CustomerPaymentHistorySummary.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
        List<String> attemptFields = Arrays.stream(PaymentAttemptSummary.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();

        assertThat(contextFields).doesNotContain("documentNumber", "email", "cpf", "cnpj");
        assertThat(historyFields).doesNotContain("documentNumber", "email", "cpf", "cnpj");
        assertThat(attemptFields).doesNotContain("documentNumber", "email", "cpf", "cnpj");
        assertThat(context.toString()).doesNotContain(sensitiveDocument, sensitiveEmail);
    }

    @Test
    void shouldReturnZeroDaysOverdueWhenDueDateIsInTheFuture() {
        UUID customerId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(customerId, "Pedro Lima", "pedro@empresa.com.br", "55566677788");
        OffsetDateTime futureDueDate = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC).plusDays(5);
        Invoice invoice = buildInvoice(invoiceId, customer, new BigDecimal("100.00"), futureDueDate, InvoiceStatus.PENDING);

        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByInvoiceId(invoiceId, EXPECTED_PAYMENT_SORT)).thenReturn(List.of());
        when(invoiceRepository.summarizeByCustomerId(eq(customerId), any(OffsetDateTime.class)))
                .thenReturn(new CustomerInvoiceAggregate(1L, 0L, 0L));
        when(paymentRepository.summarizeByCustomerId(customerId))
                .thenReturn(new CustomerPaymentAggregate(0L, 0L, 0L, BigDecimal.ZERO));

        OverdueInvoiceContext context = billingContextTool.getOverdueInvoiceContext(invoiceId);

        assertThat(context.daysOverdue()).isZero();
    }

    @Test
    void shouldReturnInvoicePaymentAttemptsWhenInvoiceExists() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria", "maria@empresa.com.br", "12345678901");
        Invoice invoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC),
                InvoiceStatus.PENDING
        );
        Payment payment = buildPayment(invoice, new BigDecimal("100.00"), "PIX", PaymentStatus.APPROVED);

        when(invoiceRepository.existsById(invoiceId)).thenReturn(true);
        when(paymentRepository.findByInvoiceId(invoiceId, EXPECTED_PAYMENT_SORT)).thenReturn(List.of(payment));

        List<PaymentAttemptSummary> attempts = billingContextTool.getInvoicePaymentAttempts(invoiceId);

        assertThat(attempts).hasSize(1);
        assertThat(attempts.get(0).amount()).isEqualByComparingTo("100.00");
        assertThat(attempts.get(0).paymentMethod()).isEqualTo("PIX");
        assertThat(attempts.get(0).status()).isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenListingAttemptsForNonExistentInvoice() {
        UUID invoiceId = UUID.randomUUID();

        when(invoiceRepository.existsById(invoiceId)).thenReturn(false);

        assertThatThrownBy(() -> billingContextTool.getInvoicePaymentAttempts(invoiceId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");

        verify(paymentRepository, never()).findByInvoiceId(any(), any());
    }

    @Test
    void shouldReturnCustomerPaymentHistoryWhenCustomerExists() {
        UUID customerId = UUID.randomUUID();

        when(customerRepository.existsById(customerId)).thenReturn(true);
        when(invoiceRepository.summarizeByCustomerId(eq(customerId), any(OffsetDateTime.class)))
                .thenReturn(new CustomerInvoiceAggregate(5L, 3L, 2L));
        when(paymentRepository.summarizeByCustomerId(customerId))
                .thenReturn(new CustomerPaymentAggregate(8L, 4L, 3L, new BigDecimal("1500.50")));

        CustomerPaymentHistorySummary summary = billingContextTool.getCustomerPaymentHistory(customerId);

        assertThat(summary.totalInvoices()).isEqualTo(5L);
        assertThat(summary.paidInvoices()).isEqualTo(3L);
        assertThat(summary.overdueInvoices()).isEqualTo(2L);
        assertThat(summary.totalPaymentAttempts()).isEqualTo(8L);
        assertThat(summary.approvedPayments()).isEqualTo(4L);
        assertThat(summary.declinedPayments()).isEqualTo(3L);
        assertThat(summary.totalApprovedAmount()).isEqualByComparingTo("1500.50");
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenGettingHistoryForNonExistentCustomer() {
        UUID customerId = UUID.randomUUID();

        when(customerRepository.existsById(customerId)).thenReturn(false);

        assertThatThrownBy(() -> billingContextTool.getCustomerPaymentHistory(customerId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Cliente não encontrado.");

        verify(invoiceRepository, never()).summarizeByCustomerId(any(), any());
        verify(paymentRepository, never()).summarizeByCustomerId(any());
    }

    @Test
    void shouldEnforceReadOnlyTransactionAnnotationOnBillingContextTool() {
        Transactional transactional = BillingContextTool.class.getAnnotation(Transactional.class);

        assertThat(transactional).isNotNull();
        assertThat(transactional.readOnly()).isTrue();
    }

    private Customer buildCustomer(UUID id, String name, String email, String documentNumber) {
        Customer customer = new Customer();
        customer.setId(id);
        customer.setName(name);
        customer.setEmail(email);
        customer.setDocumentNumber(documentNumber);
        return customer;
    }

    private Invoice buildInvoice(
            UUID id,
            Customer customer,
            BigDecimal amount,
            OffsetDateTime dueDate,
            InvoiceStatus status
    ) {
        Invoice invoice = new Invoice();
        invoice.setId(id);
        invoice.setCustomer(customer);
        invoice.setAmount(amount);
        invoice.setDueDate(dueDate);
        invoice.setStatus(status);
        invoice.setDescription("Mensalidade corporativa");
        return invoice;
    }

    private Payment buildPayment(Invoice invoice, BigDecimal amount, String method, PaymentStatus status) {
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setInvoice(invoice);
        payment.setAmount(amount);
        payment.setPaymentMethod(method);
        payment.setStatus(status);
        payment.setTransactionDate(OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC));
        return payment;
    }
}
