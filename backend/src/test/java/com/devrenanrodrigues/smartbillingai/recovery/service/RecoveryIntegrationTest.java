package com.devrenanrodrigues.smartbillingai.recovery.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentExecutionResult;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiAgentType;
import com.devrenanrodrigues.smartbillingai.ai.orchestrator.AiOrchestrator;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import com.devrenanrodrigues.smartbillingai.invoice.entity.Invoice;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.repository.InvoiceRepository;
import com.devrenanrodrigues.smartbillingai.recovery.agent.RecoveryAiOutput;
import com.devrenanrodrigues.smartbillingai.recovery.dto.RecoveryRecommendationResponse;
import com.devrenanrodrigues.smartbillingai.recovery.entity.RiskLevel;
import com.devrenanrodrigues.smartbillingai.recovery.repository.RecoveryRecommendationRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
class RecoveryIntegrationTest {

    @Autowired
    private RecoveryService recoveryService;

    @Autowired
    private RecoveryRecommendationRepository recoveryRecommendationRepository;

    @Autowired
    private InvoiceRepository invoiceRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @MockitoBean
    private AiOrchestrator aiOrchestrator;

    private final List<UUID> createdRecommendationIds = new ArrayList<>();
    private final List<UUID> createdInvoiceIds = new ArrayList<>();
    private final List<UUID> createdCustomerIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestRecords() {
        if (!createdRecommendationIds.isEmpty()) {
            recoveryRecommendationRepository.deleteAllById(createdRecommendationIds);
            createdRecommendationIds.clear();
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
    void shouldAnalyzeOverdueInvoicePersistInPostgresqlAndQueryInDescendingOrder() {
        Customer customer = persistCustomer("Patrícia Almeida");
        Invoice overdueInvoice = persistInvoice(
                customer,
                new BigDecimal("480.00"),
                OffsetDateTime.now().minusDays(6),
                InvoiceStatus.PENDING
        );

        RecoveryAiOutput firstOutput = new RecoveryAiOutput(
                RiskLevel.MEDIUM,
                "Enviar lembrete com resumo do saldo em aberto.",
                "Olá Patrícia Almeida, identificamos sua fatura vencida."
        );
        RecoveryAiOutput secondOutput = new RecoveryAiOutput(
                RiskLevel.HIGH,
                "Escalonar contato para equipe financeira.",
                "Olá Patrícia Almeida, reforçamos o aviso sobre sua fatura vencida."
        );

        when(aiOrchestrator.executeRecoveryAnalysis(overdueInvoice.getId()))
                .thenReturn(
                        new AiAgentExecutionResult<>(
                                UUID.randomUUID(),
                                AiAgentType.RECOVERY_AGENT,
                                overdueInvoice.getId(),
                                firstOutput,
                                "gemini-2.5-flash",
                                210L,
                                100,
                                50,
                                150
                        ),
                        new AiAgentExecutionResult<>(
                                UUID.randomUUID(),
                                AiAgentType.RECOVERY_AGENT,
                                overdueInvoice.getId(),
                                secondOutput,
                                "gemini-2.5-flash",
                                230L,
                                110,
                                55,
                                165
                        )
                );

        RecoveryRecommendationResponse firstSaved = recoveryService.analyzeInvoice(overdueInvoice.getId());
        createdRecommendationIds.add(firstSaved.id());

        RecoveryRecommendationResponse secondSaved = recoveryService.analyzeInvoice(overdueInvoice.getId());
        createdRecommendationIds.add(secondSaved.id());

        RecoveryRecommendationResponse foundById = recoveryService.findById(secondSaved.id());
        assertThat(foundById.id()).isEqualTo(secondSaved.id());
        assertThat(foundById.invoiceId()).isEqualTo(overdueInvoice.getId());
        assertThat(foundById.customerId()).isEqualTo(customer.getId());
        assertThat(foundById.customerName()).isEqualTo("Patrícia Almeida");
        assertThat(foundById.riskLevel()).isEqualTo(RiskLevel.HIGH);

        List<RecoveryRecommendationResponse> invoiceHistory = recoveryService.findByInvoiceId(overdueInvoice.getId());
        assertThat(invoiceHistory).hasSize(2);
        assertThat(invoiceHistory.get(0).createdAt()).isAfterOrEqualTo(invoiceHistory.get(1).createdAt());
        assertThat(invoiceHistory).extracting(RecoveryRecommendationResponse::id)
                .containsExactly(secondSaved.id(), firstSaved.id());

        List<RecoveryRecommendationResponse> allRecommendations = recoveryService.findAll();
        assertThat(allRecommendations).extracting(RecoveryRecommendationResponse::id)
                .contains(firstSaved.id(), secondSaved.id());
    }

    @Test
    void shouldRejectIneligibleInvoicesBeforeCallingAiOrchestratorInPostgresql() {
        Customer customer = persistCustomer("Ricardo Nunes");
        Invoice paidInvoice = persistInvoice(
                customer,
                new BigDecimal("250.00"),
                OffsetDateTime.now().minusDays(10),
                InvoiceStatus.PAID
        );
        Invoice futureInvoice = persistInvoice(
                customer,
                new BigDecimal("250.00"),
                OffsetDateTime.now().plusDays(10),
                InvoiceStatus.PENDING
        );

        assertThatThrownBy(() -> recoveryService.analyzeInvoice(paidInvoice.getId()))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível gerar recomendação de recuperação para uma fatura já paga.");

        assertThatThrownBy(() -> recoveryService.analyzeInvoice(futureInvoice.getId()))
                .isInstanceOf(ConflictException.class)
                .hasMessage("A fatura ainda não está vencida para análise de recuperação.");

        verifyNoInteractions(aiOrchestrator);
    }

    @Test
    void shouldRejectPersistenceWhenInvoiceIsPaidWhileAiIsRunningInPostgresql() {
        Customer customer = persistCustomer("Juliana Rocha");
        Invoice overdueInvoice = persistInvoice(
                customer,
                new BigDecimal("600.00"),
                OffsetDateTime.now().minusDays(9),
                InvoiceStatus.OVERDUE
        );

        RecoveryAiOutput aiOutput = new RecoveryAiOutput(
                RiskLevel.HIGH,
                "Contato direto.",
                "Olá Juliana Rocha, sua fatura está em aberto."
        );

        when(aiOrchestrator.executeRecoveryAnalysis(overdueInvoice.getId())).thenAnswer(invocation -> {
            Invoice current = invoiceRepository.findById(overdueInvoice.getId()).orElseThrow();
            current.setStatus(InvoiceStatus.PAID);
            invoiceRepository.saveAndFlush(current);
            return new AiAgentExecutionResult<>(
                    UUID.randomUUID(),
                    AiAgentType.RECOVERY_AGENT,
                    overdueInvoice.getId(),
                    aiOutput,
                    "gemini-2.5-flash",
                    350L,
                    120,
                    60,
                    180
            );
        });

        assertThatThrownBy(() -> recoveryService.analyzeInvoice(overdueInvoice.getId()))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível gerar recomendação de recuperação para uma fatura já paga.");

        assertThat(recoveryRecommendationRepository.findByInvoiceIdOrderByCreatedAtDesc(overdueInvoice.getId()))
                .isEmpty();
    }

    private Customer persistCustomer(String name) {
        String suffix = UUID.randomUUID().toString();
        Customer customer = new Customer();
        customer.setName(name);
        customer.setEmail("recovery-" + suffix + "@empresa.com.br");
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
        invoice.setDescription("Fatura teste recovery");
        Invoice saved = invoiceRepository.saveAndFlush(invoice);
        createdInvoiceIds.add(saved.getId());
        return saved;
    }
}
