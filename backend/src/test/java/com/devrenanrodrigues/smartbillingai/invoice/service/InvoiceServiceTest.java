package com.devrenanrodrigues.smartbillingai.invoice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.invoice.dto.CreateInvoiceRequest;
import com.devrenanrodrigues.smartbillingai.invoice.dto.InvoiceResponse;
import com.devrenanrodrigues.smartbillingai.invoice.dto.UpdateInvoiceRequest;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
class InvoiceServiceTest {

    @Mock
    private InvoiceRepository invoiceRepository;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @InjectMocks
    private InvoiceService invoiceService;

    @Test
    void shouldCreateInvoiceWithPendingStatusAndTrimmedDescription() {
        UUID customerId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(customerId, "Maria Oliveira");
        OffsetDateTime dueDate = OffsetDateTime.of(2026, 12, 31, 23, 59, 59, 0, ZoneOffset.ofHours(-3));
        OffsetDateTime now = OffsetDateTime.now();
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                customerId,
                new BigDecimal("499.90"),
                dueDate,
                "  Mensalidade corporativa  "
        );

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(invocation -> {
            Invoice saved = invocation.getArgument(0);
            saved.setId(invoiceId);
            saved.setCreatedAt(now);
            saved.setUpdatedAt(now);
            return saved;
        });

        InvoiceResponse response = invoiceService.create(request);

        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoiceRepository).save(captor.capture());

        Invoice capturedInvoice = captor.getValue();
        assertThat(capturedInvoice.getCustomer()).isEqualTo(customer);
        assertThat(capturedInvoice.getAmount()).isEqualByComparingTo("499.90");
        assertThat(capturedInvoice.getDueDate()).isEqualTo(dueDate);
        assertThat(capturedInvoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(capturedInvoice.getDescription()).isEqualTo("Mensalidade corporativa");

        assertThat(response.id()).isEqualTo(invoiceId);
        assertThat(response.customerId()).isEqualTo(customerId);
        assertThat(response.customerName()).isEqualTo("Maria Oliveira");
        assertThat(response.amount()).isEqualByComparingTo("499.90");
        assertThat(response.dueDate()).isEqualTo(dueDate);
        assertThat(response.status()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(response.description()).isEqualTo("Mensalidade corporativa");
        assertThat(response.createdAt()).isEqualTo(now);
        assertThat(response.updatedAt()).isEqualTo(now);
    }

    @Test
    void shouldStoreNullDescriptionWhenBlankDescriptionIsProvided() {
        UUID customerId = UUID.randomUUID();
        Customer customer = buildCustomer(customerId, "Maria Oliveira");
        OffsetDateTime dueDate = OffsetDateTime.of(2026, 12, 31, 23, 59, 59, 0, ZoneOffset.ofHours(-3));
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                customerId,
                new BigDecimal("150.00"),
                dueDate,
                "   "
        );

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(invoiceRepository.save(any(Invoice.class))).thenAnswer(invocation -> {
            Invoice saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            saved.setCreatedAt(OffsetDateTime.now());
            saved.setUpdatedAt(OffsetDateTime.now());
            return saved;
        });

        InvoiceResponse response = invoiceService.create(request);

        assertThat(response.description()).isNull();
        assertThat(response.status()).isEqualTo(InvoiceStatus.PENDING);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenCreatingInvoiceForNonExistentCustomer() {
        UUID customerId = UUID.randomUUID();
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                customerId,
                new BigDecimal("100.00"),
                OffsetDateTime.now().plusDays(10),
                "Fatura teste"
        );

        when(customerRepository.findById(customerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> invoiceService.create(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Cliente não encontrado.");

        verify(invoiceRepository, never()).save(any(Invoice.class));
    }

    @Test
    void shouldReturnAllInvoicesOrderedByDueDate() {
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice first = buildInvoice(
                UUID.randomUUID(),
                customer,
                new BigDecimal("100.00"),
                OffsetDateTime.now().plusDays(5),
                InvoiceStatus.PENDING
        );
        Invoice second = buildInvoice(
                UUID.randomUUID(),
                customer,
                new BigDecimal("250.00"),
                OffsetDateTime.now().plusDays(15),
                InvoiceStatus.PAID
        );

        when(invoiceRepository.findAll(Sort.by(Sort.Direction.ASC, "dueDate")))
                .thenReturn(List.of(first, second));

        List<InvoiceResponse> responses = invoiceService.findAll();

        assertThat(responses).hasSize(2);
        assertThat(responses.get(0).amount()).isEqualByComparingTo("100.00");
        assertThat(responses.get(1).amount()).isEqualByComparingTo("250.00");
    }

    @Test
    void shouldReturnInvoiceWhenFoundById() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice invoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().plusDays(10),
                InvoiceStatus.PENDING
        );

        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(invoice));

        InvoiceResponse response = invoiceService.findById(invoiceId);

        assertThat(response.id()).isEqualTo(invoiceId);
        assertThat(response.customerId()).isEqualTo(customer.getId());
        assertThat(response.customerName()).isEqualTo("Maria Oliveira");
        assertThat(response.amount()).isEqualByComparingTo("300.00");
        assertThat(response.status()).isEqualTo(InvoiceStatus.PENDING);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenInvoiceNotFoundById() {
        UUID invoiceId = UUID.randomUUID();

        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> invoiceService.findById(invoiceId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");
    }

    @Test
    void shouldReturnInvoicesByCustomerIdWhenCustomerExists() {
        UUID customerId = UUID.randomUUID();
        Customer customer = buildCustomer(customerId, "Maria Oliveira");
        Invoice invoice = buildInvoice(
                UUID.randomUUID(),
                customer,
                new BigDecimal("420.00"),
                OffsetDateTime.now().plusDays(7),
                InvoiceStatus.PENDING
        );

        when(customerRepository.existsById(customerId)).thenReturn(true);
        when(invoiceRepository.findByCustomerId(customerId, Sort.by(Sort.Direction.ASC, "dueDate")))
                .thenReturn(List.of(invoice));

        List<InvoiceResponse> responses = invoiceService.findByCustomerId(customerId);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).customerId()).isEqualTo(customerId);
        assertThat(responses.get(0).customerName()).isEqualTo("Maria Oliveira");
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenListingInvoicesForNonExistentCustomer() {
        UUID customerId = UUID.randomUUID();

        when(customerRepository.existsById(customerId)).thenReturn(false);

        assertThatThrownBy(() -> invoiceService.findByCustomerId(customerId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Cliente não encontrado.");

        verify(invoiceRepository, never()).findByCustomerId(any(), any());
    }

    @Test
    void shouldUpdatePendingInvoiceSuccessfully() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice existingInvoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().plusDays(10),
                InvoiceStatus.PENDING
        );
        OffsetDateTime newDueDate = OffsetDateTime.now().plusDays(20);
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(
                new BigDecimal("450.50"),
                newDueDate,
                "  Descrição atualizada  "
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(existingInvoice));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED))
                .thenReturn(BigDecimal.ZERO);
        when(invoiceRepository.saveAndFlush(existingInvoice)).thenReturn(existingInvoice);

        InvoiceResponse response = invoiceService.update(invoiceId, request);

        assertThat(response.id()).isEqualTo(invoiceId);
        assertThat(response.amount()).isEqualByComparingTo("450.50");
        assertThat(response.dueDate()).isEqualTo(newDueDate);
        assertThat(response.description()).isEqualTo("Descrição atualizada");
        assertThat(response.status()).isEqualTo(InvoiceStatus.PENDING);
        verify(invoiceRepository).saveAndFlush(existingInvoice);
    }

    @Test
    void shouldUpdateOverdueInvoiceSuccessfully() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice existingInvoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().minusDays(5),
                InvoiceStatus.OVERDUE
        );
        OffsetDateTime newDueDate = OffsetDateTime.now().plusDays(5);
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(
                new BigDecimal("330.00"),
                newDueDate,
                "Fatura renegociada"
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(existingInvoice));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED))
                .thenReturn(BigDecimal.ZERO);
        when(invoiceRepository.saveAndFlush(existingInvoice)).thenReturn(existingInvoice);

        InvoiceResponse response = invoiceService.update(invoiceId, request);

        assertThat(response.amount()).isEqualByComparingTo("330.00");
        assertThat(response.dueDate()).isEqualTo(newDueDate);
        assertThat(response.status()).isEqualTo(InvoiceStatus.OVERDUE);
        verify(invoiceRepository).saveAndFlush(existingInvoice);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenUpdatingNonExistentInvoice() {
        UUID invoiceId = UUID.randomUUID();
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(
                new BigDecimal("100.00"),
                OffsetDateTime.now().plusDays(5),
                "Fatura"
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> invoiceService.update(invoiceId, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");

        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenUpdatingCancelledInvoice() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice cancelledInvoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().plusDays(5),
                InvoiceStatus.CANCELLED
        );
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(
                new BigDecimal("350.00"),
                OffsetDateTime.now().plusDays(10),
                "Nova descrição"
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(cancelledInvoice));

        assertThatThrownBy(() -> invoiceService.update(invoiceId, request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível atualizar uma fatura cancelada.");

        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenUpdatingPaidInvoice() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice paidInvoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().plusDays(5),
                InvoiceStatus.PAID
        );
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(
                new BigDecimal("350.00"),
                OffsetDateTime.now().plusDays(10),
                "Nova descrição"
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(paidInvoice));

        assertThatThrownBy(() -> invoiceService.update(invoiceId, request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível atualizar uma fatura já paga.");

        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenUpdatingInvoiceAmountToNotExceedApprovedPayments() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice pendingInvoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().plusDays(5),
                InvoiceStatus.PENDING
        );
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(
                new BigDecimal("150.00"),
                OffsetDateTime.now().plusDays(10),
                "Tentativa de redução"
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(pendingInvoice));
        when(paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED))
                .thenReturn(new BigDecimal("150.00"));

        assertThatThrownBy(() -> invoiceService.update(invoiceId, request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("O valor da fatura deve ser maior que o total de pagamentos já aprovados.");

        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    @Test
    void shouldCancelPendingInvoiceSuccessfully() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice pendingInvoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().plusDays(5),
                InvoiceStatus.PENDING
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(pendingInvoice));
        when(paymentRepository.existsByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED)).thenReturn(false);
        when(invoiceRepository.saveAndFlush(pendingInvoice)).thenReturn(pendingInvoice);

        InvoiceResponse response = invoiceService.cancel(invoiceId);

        assertThat(response.status()).isEqualTo(InvoiceStatus.CANCELLED);
        verify(invoiceRepository).saveAndFlush(pendingInvoice);
    }

    @Test
    void shouldCancelOverdueInvoiceSuccessfully() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice overdueInvoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().minusDays(5),
                InvoiceStatus.OVERDUE
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(overdueInvoice));
        when(paymentRepository.existsByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED)).thenReturn(false);
        when(invoiceRepository.saveAndFlush(overdueInvoice)).thenReturn(overdueInvoice);

        InvoiceResponse response = invoiceService.cancel(invoiceId);

        assertThat(response.status()).isEqualTo(InvoiceStatus.CANCELLED);
        verify(invoiceRepository).saveAndFlush(overdueInvoice);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenCancellingNonExistentInvoice() {
        UUID invoiceId = UUID.randomUUID();

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> invoiceService.cancel(invoiceId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Fatura não encontrada.");

        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenCancellingPaidInvoice() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice paidInvoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().plusDays(5),
                InvoiceStatus.PAID
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(paidInvoice));

        assertThatThrownBy(() -> invoiceService.cancel(invoiceId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível cancelar uma fatura já paga.");

        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenCancellingAlreadyCancelledInvoice() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice cancelledInvoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().plusDays(5),
                InvoiceStatus.CANCELLED
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(cancelledInvoice));

        assertThatThrownBy(() -> invoiceService.cancel(invoiceId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("A fatura já está cancelada.");

        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenCancellingInvoiceWithApprovedPayments() {
        UUID invoiceId = UUID.randomUUID();
        Customer customer = buildCustomer(UUID.randomUUID(), "Maria Oliveira");
        Invoice pendingInvoice = buildInvoice(
                invoiceId,
                customer,
                new BigDecimal("300.00"),
                OffsetDateTime.now().plusDays(5),
                InvoiceStatus.PENDING
        );

        when(invoiceRepository.findByIdForUpdate(invoiceId)).thenReturn(Optional.of(pendingInvoice));
        when(paymentRepository.existsByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED)).thenReturn(true);

        assertThatThrownBy(() -> invoiceService.cancel(invoiceId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível cancelar uma fatura que possui pagamentos aprovados.");

        verify(invoiceRepository, never()).saveAndFlush(any(Invoice.class));
    }

    private Customer buildCustomer(UUID id, String name) {
        OffsetDateTime now = OffsetDateTime.now();
        Customer customer = new Customer();
        customer.setId(id);
        customer.setName(name);
        customer.setEmail("cliente@empresa.com.br");
        customer.setDocumentNumber("12345678901");
        customer.setCreatedAt(now);
        customer.setUpdatedAt(now);
        return customer;
    }

    private Invoice buildInvoice(
            UUID id,
            Customer customer,
            BigDecimal amount,
            OffsetDateTime dueDate,
            InvoiceStatus status
    ) {
        OffsetDateTime now = OffsetDateTime.now();
        Invoice invoice = new Invoice();
        invoice.setId(id);
        invoice.setCustomer(customer);
        invoice.setAmount(amount);
        invoice.setDueDate(dueDate);
        invoice.setStatus(status);
        invoice.setDescription("Mensalidade");
        invoice.setCreatedAt(now);
        invoice.setUpdatedAt(now);
        return invoice;
    }
}
