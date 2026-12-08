package com.devrenanrodrigues.smartbillingai.invoice.service;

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
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InvoiceService {

    private static final String CUSTOMER_NOT_FOUND_MESSAGE = "Cliente não encontrado.";
    private static final String INVOICE_NOT_FOUND_MESSAGE = "Fatura não encontrada.";
    private static final String CANNOT_UPDATE_CANCELLED_INVOICE_MESSAGE = "Não é possível atualizar uma fatura cancelada.";
    private static final String CANNOT_UPDATE_PAID_INVOICE_MESSAGE = "Não é possível atualizar uma fatura já paga.";
    private static final String CANNOT_CANCEL_PAID_INVOICE_MESSAGE = "Não é possível cancelar uma fatura já paga.";
    private static final String CANNOT_CANCEL_INVOICE_WITH_APPROVED_PAYMENTS_MESSAGE = "Não é possível cancelar uma fatura que possui pagamentos aprovados.";
    private static final String AMOUNT_MUST_EXCEED_APPROVED_PAYMENTS_MESSAGE = "O valor da fatura deve ser maior que o total de pagamentos já aprovados.";
    private static final String INVOICE_ALREADY_CANCELLED_MESSAGE = "A fatura já está cancelada.";
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.ASC, "dueDate");

    private final InvoiceRepository invoiceRepository;
    private final CustomerRepository customerRepository;
    private final PaymentRepository paymentRepository;

    public InvoiceService(
            InvoiceRepository invoiceRepository,
            CustomerRepository customerRepository,
            PaymentRepository paymentRepository
    ) {
        this.invoiceRepository = invoiceRepository;
        this.customerRepository = customerRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional
    public InvoiceResponse create(CreateInvoiceRequest request) {
        Customer customer = customerRepository.findById(request.customerId())
                .orElseThrow(() -> new ResourceNotFoundException(CUSTOMER_NOT_FOUND_MESSAGE));

        Invoice invoice = new Invoice();
        invoice.setCustomer(customer);
        invoice.setAmount(request.amount());
        invoice.setDueDate(request.dueDate());
        invoice.setStatus(InvoiceStatus.PENDING);
        invoice.setDescription(normalizeDescription(request.description()));

        Invoice savedInvoice = invoiceRepository.save(invoice);
        return InvoiceResponse.fromEntity(savedInvoice);
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponse> findAll() {
        return invoiceRepository.findAll(DEFAULT_SORT)
                .stream()
                .map(InvoiceResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public InvoiceResponse findById(UUID id) {
        Invoice invoice = getExistingInvoice(id);
        return InvoiceResponse.fromEntity(invoice);
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponse> findByCustomerId(UUID customerId) {
        if (!customerRepository.existsById(customerId)) {
            throw new ResourceNotFoundException(CUSTOMER_NOT_FOUND_MESSAGE);
        }

        return invoiceRepository.findByCustomerId(customerId, DEFAULT_SORT)
                .stream()
                .map(InvoiceResponse::fromEntity)
                .toList();
    }

    @Transactional
    public InvoiceResponse update(UUID id, UpdateInvoiceRequest request) {
        Invoice invoice = getExistingInvoiceForUpdate(id);
        validateInvoiceCanBeUpdated(invoice, request.amount());

        invoice.setAmount(request.amount());
        invoice.setDueDate(request.dueDate());
        invoice.setDescription(normalizeDescription(request.description()));

        Invoice updatedInvoice = invoiceRepository.saveAndFlush(invoice);
        return InvoiceResponse.fromEntity(updatedInvoice);
    }

    @Transactional
    public InvoiceResponse cancel(UUID id) {
        Invoice invoice = getExistingInvoiceForUpdate(id);
        validateInvoiceCanBeCancelled(invoice);

        invoice.setStatus(InvoiceStatus.CANCELLED);

        Invoice cancelledInvoice = invoiceRepository.saveAndFlush(invoice);
        return InvoiceResponse.fromEntity(cancelledInvoice);
    }

    private Invoice getExistingInvoice(UUID id) {
        return invoiceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(INVOICE_NOT_FOUND_MESSAGE));
    }

    private Invoice getExistingInvoiceForUpdate(UUID id) {
        return invoiceRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(INVOICE_NOT_FOUND_MESSAGE));
    }

    private void validateInvoiceCanBeUpdated(Invoice invoice, BigDecimal newAmount) {
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new ConflictException(CANNOT_UPDATE_CANCELLED_INVOICE_MESSAGE);
        }
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new ConflictException(CANNOT_UPDATE_PAID_INVOICE_MESSAGE);
        }
        BigDecimal approvedAmount = paymentRepository.sumAmountByInvoiceIdAndStatus(
                invoice.getId(),
                PaymentStatus.APPROVED
        );
        if (approvedAmount != null
                && approvedAmount.compareTo(BigDecimal.ZERO) > 0
                && newAmount.compareTo(approvedAmount) <= 0) {
            throw new ConflictException(AMOUNT_MUST_EXCEED_APPROVED_PAYMENTS_MESSAGE);
        }
    }

    private void validateInvoiceCanBeCancelled(Invoice invoice) {
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new ConflictException(CANNOT_CANCEL_PAID_INVOICE_MESSAGE);
        }
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new ConflictException(INVOICE_ALREADY_CANCELLED_MESSAGE);
        }
        if (paymentRepository.existsByInvoiceIdAndStatus(invoice.getId(), PaymentStatus.APPROVED)) {
            throw new ConflictException(CANNOT_CANCEL_INVOICE_WITH_APPROVED_PAYMENTS_MESSAGE);
        }
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        return description.trim();
    }
}
