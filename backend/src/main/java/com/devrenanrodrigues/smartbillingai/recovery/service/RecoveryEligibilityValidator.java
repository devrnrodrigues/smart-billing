package com.devrenanrodrigues.smartbillingai.recovery.service;

import com.devrenanrodrigues.smartbillingai.ai.tool.OverdueInvoiceContext;
import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class RecoveryEligibilityValidator {

    private static final String PAID_INVOICE_MESSAGE = "Não é possível gerar recomendação de recuperação para uma fatura já paga.";
    private static final String CANCELLED_INVOICE_MESSAGE = "Não é possível gerar recomendação de recuperação para uma fatura cancelada.";
    private static final String NOT_OVERDUE_INVOICE_MESSAGE = "A fatura ainda não está vencida para análise de recuperação.";
    private static final String NO_REMAINING_BALANCE_MESSAGE = "A fatura não possui saldo pendente para análise de recuperação.";

    private final Clock clock;

    @Autowired
    public RecoveryEligibilityValidator() {
        this(Clock.systemDefaultZone());
    }

    RecoveryEligibilityValidator(Clock clock) {
        this.clock = clock;
    }

    public void validate(OverdueInvoiceContext context) {
        InvoiceStatus status = context.invoiceStatus();
        if (status == InvoiceStatus.PAID) {
            throw new ConflictException(PAID_INVOICE_MESSAGE);
        }
        if (status == InvoiceStatus.CANCELLED) {
            throw new ConflictException(CANCELLED_INVOICE_MESSAGE);
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        if (status == InvoiceStatus.PENDING && !context.dueDate().isBefore(now)) {
            throw new ConflictException(NOT_OVERDUE_INVOICE_MESSAGE);
        }

        if (context.remainingBalance() == null || context.remainingBalance().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ConflictException(NO_REMAINING_BALANCE_MESSAGE);
        }
    }
}
