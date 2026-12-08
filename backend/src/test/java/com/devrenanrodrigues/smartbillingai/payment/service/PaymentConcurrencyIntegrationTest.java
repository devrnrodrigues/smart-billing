package com.devrenanrodrigues.smartbillingai.payment.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.invoice.service.InvoiceService;
import com.devrenanrodrigues.smartbillingai.payment.dto.CreatePaymentRequest;
import com.devrenanrodrigues.smartbillingai.payment.dto.PaymentResponse;
import com.devrenanrodrigues.smartbillingai.payment.dto.PaymentSimulationResult;
import com.devrenanrodrigues.smartbillingai.payment.dto.SimulatePaymentRequest;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class PaymentConcurrencyIntegrationTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private InvoiceService invoiceService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private InvoiceRepository invoiceRepository;

    @Autowired
    private CustomerRepository customerRepository;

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
    void shouldPreventDuplicateSimulationOfSamePaymentUnderConcurrency() throws Exception {
        Invoice invoice = persistInvoice(new BigDecimal("100.00"));
        PaymentResponse createdPayment = createTrackedPayment(invoice.getId(), new BigDecimal("100.00"));

        List<ExecutionOutcome> outcomes = executeConcurrently(
                () -> paymentService.simulate(
                        createdPayment.id(),
                        new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
                ),
                () -> paymentService.simulate(
                        createdPayment.id(),
                        new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
                )
        );

        long successCount = outcomes.stream().filter(ExecutionOutcome::succeeded).count();
        long conflictCount = outcomes.stream().filter(ExecutionOutcome::isConflict).count();

        assertThat(successCount).isEqualTo(1);
        assertThat(conflictCount).isEqualTo(1);

        Invoice persistedInvoice = invoiceRepository.findById(invoice.getId()).orElseThrow();
        BigDecimal approvedTotal = paymentRepository.sumAmountByInvoiceIdAndStatus(
                invoice.getId(),
                PaymentStatus.APPROVED
        );
        assertThat(persistedInvoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(approvedTotal).isEqualByComparingTo("100.00");
    }

    @Test
    void shouldPreventConcurrentApprovalsFromExceedingInvoiceAmount() throws Exception {
        Invoice invoice = persistInvoice(new BigDecimal("100.00"));
        PaymentResponse firstPayment = createTrackedPayment(invoice.getId(), new BigDecimal("70.00"));
        PaymentResponse secondPayment = createTrackedPayment(invoice.getId(), new BigDecimal("70.00"));

        List<ExecutionOutcome> outcomes = executeConcurrently(
                () -> paymentService.simulate(
                        firstPayment.id(),
                        new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
                ),
                () -> paymentService.simulate(
                        secondPayment.id(),
                        new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
                )
        );

        long successCount = outcomes.stream().filter(ExecutionOutcome::succeeded).count();
        long conflictCount = outcomes.stream().filter(ExecutionOutcome::isConflict).count();

        assertThat(successCount).isEqualTo(1);
        assertThat(conflictCount).isEqualTo(1);

        Invoice persistedInvoice = invoiceRepository.findById(invoice.getId()).orElseThrow();
        BigDecimal approvedTotal = paymentRepository.sumAmountByInvoiceIdAndStatus(
                invoice.getId(),
                PaymentStatus.APPROVED
        );
        assertThat(persistedInvoice.getStatus()).isEqualTo(InvoiceStatus.PENDING);
        assertThat(approvedTotal).isEqualByComparingTo("70.00");
    }

    @Test
    void shouldAllowConcurrentPartialPaymentsThatExactlySettleInvoice() throws Exception {
        Invoice invoice = persistInvoice(new BigDecimal("100.00"));
        PaymentResponse firstPayment = createTrackedPayment(invoice.getId(), new BigDecimal("40.00"));
        PaymentResponse secondPayment = createTrackedPayment(invoice.getId(), new BigDecimal("60.00"));

        List<ExecutionOutcome> outcomes = executeConcurrently(
                () -> paymentService.simulate(
                        firstPayment.id(),
                        new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
                ),
                () -> paymentService.simulate(
                        secondPayment.id(),
                        new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
                )
        );

        assertThat(outcomes).allMatch(ExecutionOutcome::succeeded);

        Invoice persistedInvoice = invoiceRepository.findById(invoice.getId()).orElseThrow();
        BigDecimal approvedTotal = paymentRepository.sumAmountByInvoiceIdAndStatus(
                invoice.getId(),
                PaymentStatus.APPROVED
        );
        assertThat(persistedInvoice.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThat(approvedTotal).isEqualByComparingTo("100.00");
    }

    @Test
    void shouldSerializeConcurrentInvoiceCancellationAndPaymentApproval() throws Exception {
        Invoice invoice = persistInvoice(new BigDecimal("100.00"));
        PaymentResponse payment = createTrackedPayment(invoice.getId(), new BigDecimal("100.00"));

        List<ExecutionOutcome> outcomes = executeConcurrently(
                () -> invoiceService.cancel(invoice.getId()),
                () -> paymentService.simulate(
                        payment.id(),
                        new SimulatePaymentRequest(PaymentSimulationResult.APPROVED)
                )
        );

        long successCount = outcomes.stream().filter(ExecutionOutcome::succeeded).count();
        long conflictCount = outcomes.stream().filter(ExecutionOutcome::isConflict).count();

        assertThat(successCount).isEqualTo(1);
        assertThat(conflictCount).isEqualTo(1);

        Invoice persistedInvoice = invoiceRepository.findById(invoice.getId()).orElseThrow();
        PaymentStatus persistedPaymentStatus = paymentRepository.findById(payment.id()).orElseThrow().getStatus();

        boolean paidConsistently = persistedInvoice.getStatus() == InvoiceStatus.PAID
                && persistedPaymentStatus == PaymentStatus.APPROVED;
        boolean cancelledConsistently = persistedInvoice.getStatus() == InvoiceStatus.CANCELLED
                && persistedPaymentStatus == PaymentStatus.PENDING;

        assertThat(paidConsistently || cancelledConsistently).isTrue();
    }

    private Invoice persistInvoice(BigDecimal amount) {
        String suffix = UUID.randomUUID().toString();
        Customer customer = new Customer();
        customer.setName("Cliente Concorrência");
        customer.setEmail("concorrencia-" + suffix + "@empresa.com.br");
        customer.setDocumentNumber(suffix.replace("-", "").substring(0, 14));
        Customer savedCustomer = customerRepository.saveAndFlush(customer);
        createdCustomerIds.add(savedCustomer.getId());

        Invoice invoice = new Invoice();
        invoice.setCustomer(savedCustomer);
        invoice.setAmount(amount);
        invoice.setDueDate(OffsetDateTime.now().plusDays(10));
        invoice.setStatus(InvoiceStatus.PENDING);
        invoice.setDescription("Fatura teste concorrência");
        Invoice savedInvoice = invoiceRepository.saveAndFlush(invoice);
        createdInvoiceIds.add(savedInvoice.getId());
        return savedInvoice;
    }

    private PaymentResponse createTrackedPayment(UUID invoiceId, BigDecimal amount) {
        PaymentResponse response = paymentService.create(new CreatePaymentRequest(invoiceId, amount, "PIX"));
        createdPaymentIds.add(response.id());
        return response;
    }

    private List<ExecutionOutcome> executeConcurrently(Callable<?> firstTask, Callable<?> secondTask) throws Exception {
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<ExecutionOutcome> firstFuture = executor.submit(() -> runSynchronized(firstTask, readyLatch, startLatch));
            Future<ExecutionOutcome> secondFuture = executor.submit(() -> runSynchronized(secondTask, readyLatch, startLatch));

            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();

            return List.of(
                    firstFuture.get(15, TimeUnit.SECONDS),
                    secondFuture.get(15, TimeUnit.SECONDS)
            );
        } finally {
            executor.shutdownNow();
        }
    }

    private ExecutionOutcome runSynchronized(
            Callable<?> task,
            CountDownLatch readyLatch,
            CountDownLatch startLatch
    ) {
        readyLatch.countDown();
        try {
            startLatch.await(10, TimeUnit.SECONDS);
            task.call();
            return new ExecutionOutcome(true, null);
        } catch (Throwable throwable) {
            return new ExecutionOutcome(false, throwable);
        }
    }

    private record ExecutionOutcome(boolean succeeded, Throwable error) {

        boolean isConflict() {
            return !succeeded && error instanceof ConflictException;
        }
    }
}
