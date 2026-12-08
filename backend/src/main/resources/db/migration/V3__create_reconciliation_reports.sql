CREATE TABLE reconciliation_reports (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    total_invoices BIGINT NOT NULL,
    reconciled_invoices BIGINT NOT NULL,
    divergent_invoices BIGINT NOT NULL,
    total_divergences BIGINT NOT NULL,
    total_billed_amount NUMERIC(19, 2) NOT NULL,
    total_approved_paid_amount NUMERIC(19, 2) NOT NULL,
    overall_status VARCHAR(20) NOT NULL,
    executive_summary VARCHAR(1000) NOT NULL,
    key_findings JSONB NOT NULL,
    recommended_actions JSONB NOT NULL,
    reconciliation_snapshot JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_reconciliation_reports PRIMARY KEY (id),
    CONSTRAINT chk_reconciliation_reports_total_invoices CHECK (total_invoices >= 0),
    CONSTRAINT chk_reconciliation_reports_reconciled_invoices CHECK (reconciled_invoices >= 0),
    CONSTRAINT chk_reconciliation_reports_divergent_invoices CHECK (divergent_invoices >= 0),
    CONSTRAINT chk_reconciliation_reports_total_divergences CHECK (total_divergences >= 0),
    CONSTRAINT chk_reconciliation_reports_total_billed_amount CHECK (total_billed_amount >= 0),
    CONSTRAINT chk_reconciliation_reports_total_approved_paid_amount CHECK (total_approved_paid_amount >= 0),
    CONSTRAINT chk_reconciliation_reports_overall_status CHECK (overall_status IN ('RECONCILED', 'ATTENTION', 'CRITICAL'))
);

CREATE INDEX idx_reconciliation_reports_created_at ON reconciliation_reports (created_at DESC);
CREATE INDEX idx_reconciliation_reports_overall_status ON reconciliation_reports (overall_status);
