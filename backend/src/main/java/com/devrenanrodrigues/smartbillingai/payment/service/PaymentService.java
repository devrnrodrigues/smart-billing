package com.devrenanrodrigues.smartbillingai.payment.service;

import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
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
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

    private static final String INVOICE_NOT_FOUND_MESSAGE = "Fatura não encontrada.";
    private static final String PAYMENT_NOT_FOUND_MESSAGE = "Pagamento não encontrado.";
    private static final String CANNOT_PAY_CANCELLED_INVOICE_MESSAGE = "Não é possível registrar pagamento para uma fatura cancelada.";
    private static final String CANNOT_PAY_PAID_INVOICE_MESSAGE = "Não é possível registrar pagamento para uma fatura já paga.";
    private static final String CANNOT_APPROVE_FOR_CANCELLED_INVOICE_MESSAGE = "Não é possível aprovar pagamento para uma fatura cancelada.";
    private static final String CANNOT_APPROVE_FOR_PAID_INVOICE_MESSAGE = "Não é possível aprovar pagamento para uma fatura já paga.";
    private static final String PAYMENT_EXCEEDS_REMAINING_BALANCE_MESSAGE = "O valor do pagamento excede o saldo pendente da fatura.";
    private static final String APPROVED_PAYMENTS_EXCEED_INVOICE_MESSAGE = "O total de pagamentos aprovados não pode ultrapassar o valor da fatura.";
    private static final String ONLY_PENDING_PAYMENTS_CAN_BE_SIMULATED_MESSAGE = "Apenas pagamentos pendentes podem ser simulados.";
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "transactionDate");

    private final PaymentRepository paymentRepository;
    private final InvoiceRepository invoiceRepository;

    public PaymentService(PaymentRepository paymentRepository, InvoiceRepository invoiceRepository) {
        this.paymentRepository = paymentRepository;
        this.invoiceRepository = invoiceRepository;
    }

    @Transactional
    public PaymentResponse create(CreatePaymentRequest request) {
        Invoice invoice = invoiceRepository.findByIdForUpdate(request.invoiceId())
                .orElseThrow(() -> new ResourceNotFoundException(INVOICE_NOT_FOUND_MESSAGE));

        validateInvoiceAcceptsNewPayment(invoice);

        BigDecimal approvedAmount = getApprovedPaymentsTotal(invoice.getId());
        BigDecimal remainingBalance = invoice.getAmount().subtract(approvedAmount);
        if (request.amount().compareTo(remainingBalance) > 0) {
            throw new ConflictException(PAYMENT_EXCEEDS_REMAINING_BALANCE_MESSAGE);
        }

        Payment payment = new Payment();
        payment.setInvoice(invoice);
        payment.setAmount(request.amount());
        payment.setPaymentMethod(request.paymentMethod().trim());
        payment.setStatus(PaymentStatus.PENDING);
        payment.setTransactionDate(OffsetDateTime.now());

        Payment savedPayment = paymentRepository.saveAndFlush(payment);
        return PaymentResponse.fromEntity(savedPayment);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> findAll() {
        return paymentRepository.findAll(DEFAULT_SORT)
                .stream()
                .map(PaymentResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public PaymentResponse findById(UUID id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(PAYMENT_NOT_FOUND_MESSAGE));
        return PaymentResponse.fromEntity(payment);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> findByInvoiceId(UUID invoiceId) {
        if (!invoiceRepository.existsById(invoiceId)) {
            throw new ResourceNotFoundException(INVOICE_NOT_FOUND_MESSAGE);
        }

        return paymentRepository.findByInvoiceId(invoiceId, DEFAULT_SORT)
                .stream()
                .map(PaymentResponse::fromEntity)
                .toList();
    }

    @Transactional
    public PaymentResponse simulate(UUID id, SimulatePaymentRequest request) {
        UUID invoiceId = paymentRepository.findInvoiceIdById(id)
                .orElseThrow(() -> new ResourceNotFoundException(PAYMENT_NOT_FOUND_MESSAGE));

        Invoice invoice = invoiceRepository.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException(INVOICE_NOT_FOUND_MESSAGE));

        Payment payment = paymentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(PAYMENT_NOT_FOUND_MESSAGE));

        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new ConflictException(ONLY_PENDING_PAYMENTS_CAN_BE_SIMULATED_MESSAGE);
        }

        if (request.result() == PaymentSimulationResult.DECLINED) {
            payment.setStatus(PaymentStatus.DECLINED);
            payment.setTransactionDate(OffsetDateTime.now());
            Payment declinedPayment = paymentRepository.saveAndFlush(payment);
            return PaymentResponse.fromEntity(declinedPayment);
        }

        validateInvoiceAcceptsPaymentApproval(invoice);

        BigDecimal approvedAmount = getApprovedPaymentsTotal(invoice.getId());
        BigDecimal updatedApprovedTotal = approvedAmount.add(payment.getAmount());
        if (updatedApprovedTotal.compareTo(invoice.getAmount()) > 0) {
            throw new ConflictException(APPROVED_PAYMENTS_EXCEED_INVOICE_MESSAGE);
        }

        payment.setStatus(PaymentStatus.APPROVED);
        payment.setTransactionDate(OffsetDateTime.now());
        Payment approvedPayment = paymentRepository.saveAndFlush(payment);

        if (updatedApprovedTotal.compareTo(invoice.getAmount()) == 0) {
            invoice.setStatus(InvoiceStatus.PAID);
            invoiceRepository.saveAndFlush(invoice);
        }

        return PaymentResponse.fromEntity(approvedPayment);
    }

    private void validateInvoiceAcceptsNewPayment(Invoice invoice) {
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new ConflictException(CANNOT_PAY_CANCELLED_INVOICE_MESSAGE);
        }
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new ConflictException(CANNOT_PAY_PAID_INVOICE_MESSAGE);
        }
    }

    private void validateInvoiceAcceptsPaymentApproval(Invoice invoice) {
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new ConflictException(CANNOT_APPROVE_FOR_CANCELLED_INVOICE_MESSAGE);
        }
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw new ConflictException(CANNOT_APPROVE_FOR_PAID_INVOICE_MESSAGE);
        }
    }

    private BigDecimal getApprovedPaymentsTotal(UUID invoiceId) {
        BigDecimal total = paymentRepository.sumAmountByInvoiceIdAndStatus(invoiceId, PaymentStatus.APPROVED);
        return total != null ? total : BigDecimal.ZERO;
    }
}
