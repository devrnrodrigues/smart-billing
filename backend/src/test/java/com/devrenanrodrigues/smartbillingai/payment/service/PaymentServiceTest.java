package com.devrenanrodrigues.smartbillingai.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.payment.dto.CreatePaymentRequest;
import com.devrenanrodrigues.smartbillingai.payment.dto.PaymentResponse;
import com.devrenanrodrigues.smartbillingai.payment.dto.PaymentSimulationResult;
import com.devrenanrodrigues.smartbillingai.payment.dto.SimulatePaymentRequest;
import com.devrenanrodrigues.smartbillingai.payment.entity.Payment;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private InvoiceRepository invoiceRepository;

    @InjectMocks
    private PaymentService paymentService;

    @Test
    void shouldCreatePendingPaymentSuccessfullyAndTrimPaymentMethod() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("500.00"), InvoiceStatus.PENDING);
        CreatePaymentRequest request = new CreatePaymentRequest(invoiceId, new BigDecimal("200.00"), "  PIX  ");

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED)).thenReturn(null);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(invocation -> {
            Payment saved = invocation.getArgument(0);
            saved.setId(paymentId);
            saved.setCreatedAt(OffsetDateTime.now());
            return saved;
        });

        PaymentResponse response = paymentService.create(request);

        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).saveAndFlush(captor.capture());

        Payment captured = captor.getValue();
        assertThat(captured.getInvoice()).isEqualTo(invoice);
        assertThat(captured.getAmount()).isEqualByComparingTo("200.00");
        assertThat(captured.getPaymentMethod()).isEqualTo("PIX");
        assertThat(captured.getStatus()).isEqualTo(PaymentStatus.PENDING);

        assertThat(response.id()).isEqualTo(paymentId);
        assertThat(response.invoiceId()).isEqualTo(invoiceId);
        assertThat(response.amount()).isEqualByComparingTo("200.00");
        assertThat(response.paymentMethod()).isEqualTo("PIX");
        assertThat(response.status()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void shouldCreatePendingPaymentForOverdueInvoice() {
        UUID invoiceId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.OVERDUE);
        CreatePaymentRequest request = new CreatePaymentRequest(invoiceId, new BigDecimal("300.00"), "BOLETO");

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED))
                .thenReturn(BigDecimal.ZERO);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(invocation -> {
            Payment saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            saved.setCreatedAt(OffsetDateTime.now());
            return saved;
        });

        PaymentResponse response = paymentService.create(request);

        assertThat(response.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(response.amount()).isEqualByComparingTo("300.00");
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenCreatingPaymentForNonExistentInvoice() {
        UUID invoiceId = UUID.randomUUID();
        CreatePaymentRequest request = new CreatePaymentRequest(invoiceId, new BigDecimal("100.00"), "PIX");

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.create(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenCreatingPaymentForCancelledInvoice() {
        UUID invoiceId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("100.00"), InvoiceStatus.CANCELLED);
        CreatePaymentRequest request = new CreatePaymentRequest(invoiceId, new BigDecimal("100.00"), "PIX");

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));

        assertThatThrownBy(() -> paymentService.create(request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível registrar pagamento para uma fatura cancelada.");

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenCreatingPaymentForPaidInvoice() {
        UUID invoiceId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("100.00"), InvoiceStatus.PAID);
        CreatePaymentRequest request = new CreatePaymentRequest(invoiceId, new BigDecimal("100.00"), "PIX");

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));

        assertThatThrownBy(() -> paymentService.create(request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível registrar pagamento para uma fatura já paga.");

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenPaymentAmountExceedsRemainingBalance() {
        UUID invoiceId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("100.00"), InvoiceStatus.PENDING);
        CreatePaymentRequest request = new CreatePaymentRequest(invoiceId, new BigDecimal("50.01"), "PIX");

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED))
                .thenReturn(new BigDecimal("50.00"));

        assertThatThrownBy(() -> paymentService.create(request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("O valor do pagamento excede o saldo pendente da fatura.");

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void shouldReturnAllPaymentsOrderedByTransactionDateDesc() {
        Invoice invoice = buildInvoice(UUID.randomUUID(), new BigDecimal("500.00"), InvoiceStatus.PENDING);
        Payment first = buildPayment(UUID.randomUUID(), invoice, new BigDecimal("100.00"), PaymentStatus.PENDING);
        Payment second = buildPayment(UUID.randomUUID(), invoice, new BigDecimal("200.00"), PaymentStatus.APPROVED);

        when(paymentRepository.findAll(Sort.by(Sort.Direction.DESC, "transactionDate")))
                .thenReturn(List.of(first, second));

        List<PaymentResponse> responses = paymentService.findAll();

        assertThat(responses).hasSize(2);
        assertThat(responses.get(0).amount()).isEqualByComparingTo("100.00");
        assertThat(responses.get(1).amount()).isEqualByComparingTo("200.00");
    }

    @Test
    void shouldReturnPaymentByIdWhenFound() {
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(UUID.randomUUID(), new BigDecimal("500.00"), InvoiceStatus.PENDING);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("150.00"), PaymentStatus.PENDING);

        when(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment));

        PaymentResponse response = paymentService.findById(paymentId);

        assertThat(response.id()).isEqualTo(paymentId);
        assertThat(response.invoiceId()).isEqualTo(invoice.getId());
        assertThat(response.amount()).isEqualByComparingTo("150.00");
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenPaymentNotFoundById() {
        UUID paymentId = UUID.randomUUID();

        when(paymentRepository.findById(paymentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.findById(paymentId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Pagamento não encontrado.");
    }

    @Test
    void shouldReturnPaymentsByInvoiceIdWhenInvoiceExists() {
        UUID invoiceId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("500.00"), InvoiceStatus.PENDING);
        Payment payment = buildPayment(UUID.randomUUID(), invoice, new BigDecimal("150.00"), PaymentStatus.APPROVED);

        when(invoiceRepository.existsById(invoiceId)).thenReturn(true);
        when(paymentRepository.findByInvoiceId(invoiceId, Sort.by(Sort.Direction.DESC, "transactionDate")))
                .thenReturn(List.of(payment));

        List<PaymentResponse> responses = paymentService.findByInvoiceId(invoiceId);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).invoiceId()).isEqualTo(invoiceId);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenListingPaymentsForNonExistentInvoice() {
        UUID invoiceId = UUID.randomUUID();

        when(invoiceRepository.existsById(invoiceId)).thenReturn(false);

        assertThatThrownBy(() -> paymentService.findByInvoiceId(invoiceId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");

        verify(paymentRepository, never()).findByInvoiceId(any(), any());
    }

    @Test
    void shouldApproveFullPaymentAndMarkInvoiceAsPaid() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.PENDING);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("300.00"), PaymentStatus.PENDING);

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.of(invoiceId));
        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED)).thenReturn(null);
        when(paymentRepository.saveAndFlush(payment)).thenReturn(payment);

        PaymentResponse response = paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
        );

        assertThat(response.status()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        verify(paymentRepository).saveAndFlush(payment);
        verify(invoiceRepository).saveAndFlush(invoice);
    }

    @Test
    void shouldApprovePartialPaymentAndKeepPendingInvoiceAsPending() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.PENDING);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("100.00"), PaymentStatus.PENDING);

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.of(invoiceId));
        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED))
                .thenReturn(BigDecimal.ZERO);
        when(paymentRepository.saveAndFlush(payment)).thenReturn(payment);

        PaymentResponse response = paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
        );

        assertThat(response.status()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    @Test
    void shouldApprovePartialPaymentAndKeepOverdueInvoiceAsOverdue() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.OVERDUE);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("100.00"), PaymentStatus.PENDING);

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.of(invoiceId));
        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED))
                .thenReturn(BigDecimal.ZERO);
        when(paymentRepository.saveAndFlush(payment)).thenReturn(payment);

        PaymentResponse response = paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
        );

        assertThat(response.status()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.OVERDUE);
        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    @Test
    void shouldApproveFinalPartialPaymentAndMarkInvoiceAsPaid() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.OVERDUE);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("120.00"), PaymentStatus.PENDING);

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.of(invoiceId));
        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED))
                .thenReturn(new BigDecimal("180.00"));
        when(paymentRepository.saveAndFlush(payment)).thenReturn(payment);

        PaymentResponse response = paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
        );

        assertThat(response.status()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        verify(invoiceRepository).saveAndFlush(invoice);
    }

    @Test
    void shouldDeclinePendingPaymentWithoutChangingInvoiceStatus() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.PENDING);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("300.00"), PaymentStatus.PENDING);

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.of(invoiceId));
        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(payment)).thenReturn(payment);

        PaymentResponse response = paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.DECLINED)
        );

        assertThat(response.status()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(invoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenSimulatingNonExistentPayment() {
        UUID paymentId = UUID.randomUUID();

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
        ))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Pagamento não encontrado.");
    }

    @Test
    void shouldThrowConflictExceptionWhenSimulatingAlreadyApprovedPayment() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.PENDING);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("100.00"), PaymentStatus.APPROVED);

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.of(invoiceId));
        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Apenas pagamentos pendentes podem ser simulados.");

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenSimulatingAlreadyDeclinedPayment() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.PENDING);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("100.00"), PaymentStatus.DECLINED);

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.of(invoiceId));
        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.DECLINED)
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Apenas pagamentos pendentes podem ser simulados.");

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenApprovingPaymentForCancelledInvoice() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.CANCELLED);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("100.00"), PaymentStatus.PENDING);

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.of(invoiceId));
        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível aprovar pagamento para uma fatura cancelada.");

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenApprovingPaymentForPaidInvoice() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.PAID);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("100.00"), PaymentStatus.PENDING);

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.of(invoiceId));
        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível aprovar pagamento para uma fatura já paga.");

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenApprovingPaymentWouldExceedInvoiceAmount() {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Invoice invoice = buildInvoice(invoiceId, new BigDecimal("300.00"), InvoiceStatus.PENDING);
        Payment payment = buildPayment(paymentId, invoice, new BigDecimal("150.00"), PaymentStatus.PENDING);

        when(paymentRepository.findInvoiceIdById(paymentId)).thenReturn(Optional.of(invoiceId));
        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(invoice));
        when(paymentRepository.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED))
                .thenReturn(new BigDecimal("200.00"));

        assertThatThrownBy(() -> paymentService.simulate(
                paymentId,
                new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessage("O total de pagamentos aprovados não pode ultrapassar o valor da fatura.");

        verify(paymentRepository, never()).saveAndFlush(any(Payment.class));
        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    private Invoice buildInvoice(UUID id, BigDecimal amount, InvoiceStatus status) {
        OffsetDateTime now = OffsetDateTime.now();
        Customer customer = new Customer();
        customer.setId(UUID.randomUUID());
        customer.setName("Maria Oliveira");

        Invoice invoice = new Invoice();
        invoice.setId(id);
        invoice.setCustomer(customer);
        invoice.setAmount(amount);
        invoice.setDueDate(now.plusDays(10));
        invoice.setStatus(status);
        invoice.setCreatedAt(now);
        invoice.setUpdatedAt(now);
        return invoice;
    }

    private Payment buildPayment(UUID id, Invoice invoice, BigDecimal amount, PaymentStatus status) {
        OffsetDateTime now = OffsetDateTime.now();
        Payment payment = new Payment();
        payment.setId(id);
        payment.setInvoice(invoice);
        payment.setAmount(amount);
        payment.setPaymentMethod("PIX");
        payment.setStatus(status);
        payment.setTransactionDate(now);
        payment.setCreatedAt(now);
        return payment;
    }
}
