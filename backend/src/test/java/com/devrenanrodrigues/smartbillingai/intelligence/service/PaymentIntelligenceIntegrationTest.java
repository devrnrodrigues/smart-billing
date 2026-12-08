package com.devrenanrodrigues.smartbillingai.intelligence.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentExecutionResult;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentType;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiOrchestrator;
import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.intelligence.agent.PaymentIntelligenceAiOutput;
import com.devrenanrodrigues.smartbillingai.intelligence.dto.AnalyzePaymentIntelligenceRequest;
import com.devrenanrodrigues.smartbillingai.intelligence.dto.PaymentIntelligenceReportResponse;
import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentHealthStatus;
import com.devrenanrodrigues.smartbillingai.intelligence.repository.PaymentIntelligenceReportRepository;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.payment.entity.Payment;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
class PaymentIntelligenceIntegrationTest {

    @Autowired
    private PaymentIntelligenceService paymentIntelligenceService;

    @Autowired
    private PaymentIntelligenceReportRepository reportRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private InvoiceRepository invoiceRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private AiOrchestrator aiOrchestrator;

    private final List<UUID> createdReportIds = new ArrayList<>();
    private final List<UUID> createdPaymentIds = new ArrayList<>();
    private final List<UUID> createdInvoiceIds = new ArrayList<>();
    private final List<UUID> createdCustomerIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestRecords() {
        if (!createdReportIds.isEmpty()) {
            reportRepository.deleteAllById(createdReportIds);
            createdReportIds.clear();
        }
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
    void shouldExecuteV2MigrationPersistJsonbReportAndRoundTripCompleteSnapshotWithoutPii() {
        List<String> indexes = jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename = 'payment_intelligence_reports'",
                String.class
        );
        assertThat(indexes).contains(
                "idx_payment_intelligence_reports_created_at",
                "idx_payment_intelligence_reports_period",
                "idx_payment_intelligence_reports_health_status"
        );

        OffsetDateTime start = OffsetDateTime.of(2023, 8, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2023, 8, 25, 23, 59, 59, 0, ZoneOffset.UTC);

        Customer customer = persistCustomer("Empresa Privada SA");
        Invoice invoice = persistInvoice(customer, new BigDecimal("1000.00"), start.minusDays(5), InvoiceStatus.OVERDUE);

        persistPayment(invoice, new BigDecimal("300.00"), "pix", PaymentStatus.APPROVED, start.plusDays(1));
        persistPayment(invoice, new BigDecimal("200.00"), "PIX", PaymentStatus.APPROVED, start.plusDays(3));
        persistPayment(invoice, new BigDecimal("250.00"), "credit_card", PaymentStatus.DECLINED, start.plusDays(5));
        persistPayment(invoice, new BigDecimal("250.00"), "CREDIT_CARD", PaymentStatus.DECLINED, start.plusDays(6));
        persistPayment(invoice, new BigDecimal("100.00"), "BOLETO", PaymentStatus.PENDING, start.plusDays(7));

        PaymentIntelligenceAiOutput firstOutput = new PaymentIntelligenceAiOutput(
                PaymentHealthStatus.ATTENTION,
                "Taxa de aprovação em 50,00% impactada por recusas em cartão de crédito.",
                List.of("PIX atingiu 100,00% de aprovação.", "Cartão concentrou 100,00% das recusas."),
                List.of("Recusas repetidas em faturas vencidas."),
                List.of("Priorizar cobrança via PIX para clientes com falhas em cartão.")
        );
        PaymentIntelligenceAiOutput secondOutput = new PaymentIntelligenceAiOutput(
                PaymentHealthStatus.CRITICAL,
                "Cenário crítico com 50,00% de recusa no período.",
                List.of("Volume aprovado de 500,00 frente a 500,00 recusados."),
                List.of("Alta concentração de falhas em cartão."),
                List.of("Ativar fluxo preventivo de recuperação.")
        );

        when(aiOrchestrator.executePaymentIntelligenceAnalysis(any(UUID.class), any(PaymentAnalyticsContext.class)))
                .thenReturn(buildExecutionResult(firstOutput))
                .thenReturn(buildExecutionResult(secondOutput));

        AnalyzePaymentIntelligenceRequest request = new AnalyzePaymentIntelligenceRequest(start, end, null);
        PaymentIntelligenceReportResponse firstSaved = paymentIntelligenceService.analyze(request);
        createdReportIds.add(firstSaved.id());

        PaymentIntelligenceReportResponse secondSaved = paymentIntelligenceService.analyze(request);
        createdReportIds.add(secondSaved.id());

        PaymentIntelligenceReportResponse reloaded = paymentIntelligenceService.findById(firstSaved.id());
        assertThat(reloaded.id()).isEqualTo(firstSaved.id());
        assertThat(reloaded.totalTransactions()).isEqualTo(5L);
        assertThat(reloaded.decidedTransactions()).isEqualTo(4L);
        assertThat(reloaded.approvalRate()).isEqualByComparingTo("50.00");
        assertThat(reloaded.declineRate()).isEqualByComparingTo("50.00");
        assertThat(reloaded.approvedVolume()).isEqualByComparingTo("500.00");
        assertThat(reloaded.healthStatus()).isEqualTo(PaymentHealthStatus.ATTENTION);
        assertThat(reloaded.keyFindings()).containsExactlyElementsOf(firstOutput.keyFindings());
        assertThat(reloaded.detectedRisks()).containsExactlyElementsOf(firstOutput.detectedRisks());
        assertThat(reloaded.recommendations()).containsExactlyElementsOf(firstOutput.recommendations());

        PaymentAnalyticsContext snapshot = reloaded.metricsSnapshot();
        assertThat(snapshot).isNotNull();
        assertThat(snapshot.approvalRate()).isEqualByComparingTo("50.00");
        assertThat(snapshot.methodMetrics()).hasSize(3);
        assertThat(snapshot.trendBuckets()).hasSize(5);
        assertThat(snapshot.failurePatterns().invoicesWithRepeatedDeclinesCount()).isEqualTo(1L);
        assertThat(snapshot.failurePatterns().declinesOnOverdueInvoicesCount()).isEqualTo(2L);
        assertThat(snapshot.toString()).doesNotContain(
                customer.getName(),
                customer.getEmail(),
                customer.getDocumentNumber(),
                customer.getId().toString(),
                invoice.getId().toString()
        );

        List<PaymentIntelligenceReportResponse> allReports = paymentIntelligenceService.findAll();
        int secondIndex = allReports.stream().map(PaymentIntelligenceReportResponse::id).toList().indexOf(secondSaved.id());
        int firstIndex = allReports.stream().map(PaymentIntelligenceReportResponse::id).toList().indexOf(firstSaved.id());
        assertThat(secondIndex).isGreaterThanOrEqualTo(0);
        assertThat(firstIndex).isGreaterThan(secondIndex);
    }

    @Test
    void shouldRejectEmptyPeriodWithoutCallingOrchestratorOrPersistingInPostgresql() {
        long initialCount = reportRepository.count();
        OffsetDateTime start = OffsetDateTime.of(2019, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2019, 1, 15, 0, 0, 0, 0, ZoneOffset.UTC);

        assertThatThrownBy(() -> paymentIntelligenceService.analyze(
                new AnalyzePaymentIntelligenceRequest(start, end, null)
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não há pagamentos processados no período informado para gerar uma análise.");

        verifyNoInteractions(aiOrchestrator);
        assertThat(reportRepository.count()).isEqualTo(initialCount);
    }

    @Test
    void shouldNotPersistReportWhenOrchestratorThrowsExceptionInPostgresql() {
        long initialCount = reportRepository.count();
        OffsetDateTime start = OffsetDateTime.of(2023, 6, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime end = OffsetDateTime.of(2023, 6, 20, 0, 0, 0, 0, ZoneOffset.UTC);

        Customer customer = persistCustomer("Empresa Falha IA");
        Invoice invoice = persistInvoice(customer, new BigDecimal("500.00"), start.plusDays(10), InvoiceStatus.PENDING);
        persistPayment(invoice, new BigDecimal("250.00"), "PIX", PaymentStatus.APPROVED, start.plusDays(2));

        when(aiOrchestrator.executePaymentIntelligenceAnalysis(any(UUID.class), any(PaymentAnalyticsContext.class)))
                .thenThrow(new AiExecutionException(
                        AiErrorType.PROVIDER_ERROR,
                        "O serviço de inteligência artificial retornou um erro inesperado."
                ));

        assertThatThrownBy(() -> paymentIntelligenceService.analyze(
                new AnalyzePaymentIntelligenceRequest(start, end, null)
        ))
                .isInstanceOf(AiExecutionException.class);

        assertThat(reportRepository.count()).isEqualTo(initialCount);
    }

    private AiAgentExecutionResult<PaymentIntelligenceAiOutput> buildExecutionResult(
            PaymentIntelligenceAiOutput output
    ) {
        return new AiAgentExecutionResult<>(
                UUID.randomUUID(),
                AiAgentType.PAYMENT_INTELLIGENCE_AGENT,
                UUID.randomUUID(),
                output,
                "gemini-2.5-flash",
                310L,
                210,
                95,
                305
        );
    }

    private Customer persistCustomer(String name) {
        String suffix = UUID.randomUUID().toString();
        Customer customer = new Customer();
        customer.setName(name);
        customer.setEmail("intel-" + suffix + "@empresa.com.br");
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
        invoice.setDescription("Fatura teste payment intelligence");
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
