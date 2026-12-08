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
import com.devrenanrodrigues.smartbillingai.support.security.AuthenticatedCustomerPrincipal;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class CustomerSupportContextToolIntegrationTest {

    @Autowired
    private CustomerSupportContextTool customerSupportContextTool;

    @Autowired
    private InvoicePublicCodeGenerator codeGenerator;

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
    void shouldIsolateAuthenticatedCustomerDataAndExcludeAllPiiAndOtherCustomersInPostgresql() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        Customer customerA = persistCustomer("Mariana Alves Sigilosa");
        Customer customerB = persistCustomer("Roberto Intruso Confidencial");

        Invoice invoiceAOverdue = persistInvoice(
                customerA,
                new BigDecimal("500.00"),
                now.minusDays(6),
                InvoiceStatus.PENDING,
                "Assinatura Enterprise Cliente A"
        );
        Invoice invoiceAPaid = persistInvoice(
                customerA,
                new BigDecimal("250.00"),
                now.minusDays(35),
                InvoiceStatus.PAID,
                "Assinatura Anterior Cliente A"
        );

        persistPayment(invoiceAOverdue, new BigDecimal("150.00"), "PIX", PaymentStatus.APPROVED, now.minusDays(4));
        persistPayment(invoiceAOverdue, new BigDecimal("350.00"), "CREDIT_CARD", PaymentStatus.DECLINED, now.minusDays(2));
        persistPayment(invoiceAPaid, new BigDecimal("250.00"), "PIX", PaymentStatus.APPROVED, now.minusDays(36));

        Invoice invoiceBSecret = persistInvoice(
                customerB,
                new BigDecimal("99999.99"),
                now.minusDays(10),
                InvoiceStatus.OVERDUE,
                "Contrato Ultra Secreto Cliente B"
        );
        persistPayment(invoiceBSecret, new BigDecimal("99999.99"), "TED_SECRETA_B", PaymentStatus.DECLINED, now.minusDays(1));

        CustomerSupportContext contextA = customerSupportContextTool.getCustomerSupportContext(principalFor(customerA.getId()));

        assertThat(contextA.accountSummary().totalInvoicesCount()).isEqualTo(2L);
        assertThat(contextA.accountSummary().openInvoicesCount()).isEqualTo(1L);
        assertThat(contextA.accountSummary().overdueInvoicesCount()).isEqualTo(1L);
        assertThat(contextA.accountSummary().paidInvoicesCount()).isEqualTo(1L);
        assertThat(contextA.accountSummary().cancelledInvoicesCount()).isZero();
        assertThat(contextA.accountSummary().totalOpenAmount()).isEqualByComparingTo("350.00");
        assertThat(contextA.accountSummary().totalOverdueAmount()).isEqualByComparingTo("350.00");
        assertThat(contextA.accountSummary().hasPendingPaymentUnderProcessing()).isFalse();
        assertThat(contextA.accountSummary().hasRecentDeclinedPayment()).isTrue();

        assertThat(contextA.invoices()).hasSize(2);
        SupportInvoiceSnapshot firstA = contextA.invoices().get(0);
        assertThat(firstA.invoiceCode()).isEqualTo(codeGenerator.generateCode(customerA.getId(), invoiceAOverdue.getId()));
        assertThat(firstA.effectiveStatus()).isEqualTo(SupportInvoiceEffectiveStatus.OVERDUE);
        assertThat(firstA.approvedPaidAmount()).isEqualByComparingTo("150.00");
        assertThat(firstA.remainingBalance()).isEqualByComparingTo("350.00");
        assertThat(firstA.paymentAttempts()).hasSize(2);
        assertThat(firstA.paymentAttempts().get(0).status()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(firstA.paymentAttempts().get(1).status()).isEqualTo(PaymentStatus.APPROVED);

        String serializedContext = contextA.toString();
        assertThat(serializedContext).doesNotContain(
                customerA.getName(),
                customerA.getEmail(),
                customerA.getDocumentNumber(),
                customerA.getId().toString(),
                invoiceAOverdue.getId().toString(),
                invoiceAPaid.getId().toString(),
                customerB.getName(),
                customerB.getEmail(),
                customerB.getDocumentNumber(),
                customerB.getId().toString(),
                invoiceBSecret.getId().toString(),
                "99999.99",
                "Contrato Ultra Secreto Cliente B",
                "TED_SECRETA_B",
                codeGenerator.generateCode(customerB.getId(), invoiceBSecret.getId())
        );
    }

    @Test
    void shouldPreserveGlobalTotalsAcrossAllRecordsWhileBoundingDetailedInvoicesAndPaymentsInPostgresql() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Customer customer = persistCustomer("Empresa Alto Volume Ltda");

        Invoice targetOverdueInvoice = persistInvoice(
                customer,
                new BigDecimal("1000.00"),
                now.minusDays(30),
                InvoiceStatus.OVERDUE,
                "Fatura vencida mais antiga com 7 tentativas"
        );
        persistPayment(targetOverdueInvoice, new BigDecimal("200.00"), "PIX", PaymentStatus.APPROVED, now.minusDays(28));
        for (int attempt = 1; attempt <= 5; attempt++) {
            persistPayment(
                    targetOverdueInvoice,
                    new BigDecimal("800.00"),
                    "CREDIT_CARD",
                    PaymentStatus.DECLINED,
                    now.minusDays(20 - attempt)
            );
        }
        persistPayment(targetOverdueInvoice, new BigDecimal("800.00"), "BOLETO", PaymentStatus.PENDING, now.minusDays(1));

        for (int i = 1; i <= 9; i++) {
            persistInvoice(
                    customer,
                    new BigDecimal("100.00"),
                    now.minusDays(20 - i),
                    InvoiceStatus.OVERDUE,
                    "Fatura vencida lote " + i
            );
        }

        for (int i = 1; i <= 7; i++) {
            persistInvoice(
                    customer,
                    new BigDecimal("50.00"),
                    now.plusDays(i),
                    InvoiceStatus.PENDING,
                    "Fatura a vencer lote " + i
            );
        }

        for (int i = 1; i <= 4; i++) {
            Invoice paid = persistInvoice(
                    customer,
                    new BigDecimal("300.00"),
                    now.minusDays(40 + i),
                    InvoiceStatus.PAID,
                    "Fatura paga historica " + i
            );
            persistPayment(paid, new BigDecimal("300.00"), "PIX", PaymentStatus.APPROVED, now.minusDays(40 + i));
        }

        for (int i = 1; i <= 2; i++) {
            persistInvoice(
                    customer,
                    new BigDecimal("400.00"),
                    now.minusDays(60 + i),
                    InvoiceStatus.CANCELLED,
                    "Fatura cancelada historica " + i
            );
        }

        CustomerSupportContext context = customerSupportContextTool.getCustomerSupportContext(principalFor(customer.getId()));

        assertThat(context.accountSummary().totalInvoicesCount()).isEqualTo(23L);
        assertThat(context.accountSummary().openInvoicesCount()).isEqualTo(17L);
        assertThat(context.accountSummary().overdueInvoicesCount()).isEqualTo(10L);
        assertThat(context.accountSummary().paidInvoicesCount()).isEqualTo(4L);
        assertThat(context.accountSummary().cancelledInvoicesCount()).isEqualTo(2L);
        assertThat(context.accountSummary().totalOverdueAmount()).isEqualByComparingTo("1700.00");
        assertThat(context.accountSummary().totalOpenAmount()).isEqualByComparingTo("2050.00");
        assertThat(context.accountSummary().hasPendingPaymentUnderProcessing()).isTrue();
        assertThat(context.accountSummary().hasRecentDeclinedPayment()).isTrue();

        assertThat(context.invoices()).hasSize(20);
        assertThat(context.invoicesTruncated()).isTrue();
        assertThat(context.paymentsTruncated()).isTrue();

        long openSnapshotsCount = context.invoices().stream()
                .filter(inv -> inv.effectiveStatus() == SupportInvoiceEffectiveStatus.OVERDUE
                        || inv.effectiveStatus() == SupportInvoiceEffectiveStatus.PENDING_ON_TIME)
                .count();
        long historicalSnapshotsCount = context.invoices().stream()
                .filter(inv -> inv.effectiveStatus() == SupportInvoiceEffectiveStatus.PAID
                        || inv.effectiveStatus() == SupportInvoiceEffectiveStatus.CANCELLED)
                .count();
        assertThat(openSnapshotsCount).isEqualTo(15L);
        assertThat(historicalSnapshotsCount).isEqualTo(5L);

        SupportInvoiceSnapshot firstSnapshot = context.invoices().get(0);
        assertThat(firstSnapshot.invoiceCode())
                .isEqualTo(codeGenerator.generateCode(customer.getId(), targetOverdueInvoice.getId()));
        assertThat(firstSnapshot.approvedPaidAmount()).isEqualByComparingTo("200.00");
        assertThat(firstSnapshot.remainingBalance()).isEqualByComparingTo("800.00");
        assertThat(firstSnapshot.paymentAttempts()).hasSize(5);
        assertThat(firstSnapshot.hasMorePaymentAttempts()).isTrue();
        assertThat(firstSnapshot.paymentAttempts().get(0).status()).isEqualTo(PaymentStatus.PENDING);
    }

    private AuthenticatedCustomerPrincipal principalFor(UUID customerId) {
        Instant now = Instant.now();
        return new AuthenticatedCustomerPrincipal(customerId, now, now.plusSeconds(900));
    }

    private Customer persistCustomer(String name) {
        String suffix = UUID.randomUUID().toString();
        Customer customer = new Customer();
        customer.setName(name);
        customer.setEmail("support-" + suffix + "@empresa.com.br");
        customer.setDocumentNumber(suffix.replace("-", "").substring(0, 14));
        Customer saved = customerRepository.saveAndFlush(customer);
        createdCustomerIds.add(saved.getId());
        return saved;
    }

    private Invoice persistInvoice(
            Customer customer,
            BigDecimal amount,
            OffsetDateTime dueDate,
            InvoiceStatus status,
            String description
    ) {
        Invoice invoice = new Invoice();
        invoice.setCustomer(customer);
        invoice.setAmount(amount);
        invoice.setDueDate(dueDate);
        invoice.setStatus(status);
        invoice.setDescription(description);
        Invoice saved = invoiceRepository.saveAndFlush(invoice);
        createdInvoiceIds.add(saved.getId());
        return saved;
    }

    private Payment persistPayment(
            Invoice invoice,
            BigDecimal amount,
            String method,
            PaymentStatus status,
            OffsetDateTime transactionDate
    ) {
        Payment payment = new Payment();
        payment.setInvoice(invoice);
        payment.setAmount(amount);
        payment.setPaymentMethod(method);
        payment.setStatus(status);
        payment.setTransactionDate(transactionDate);
        Payment saved = paymentRepository.saveAndFlush(payment);
        createdPaymentIds.add(saved.getId());
        return saved;
    }
}
