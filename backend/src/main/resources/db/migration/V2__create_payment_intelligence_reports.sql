CREATE TABLE payment_intelligence_reports (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    period_start TIMESTAMP WITH TIME ZONE NOT NULL,
    period_end TIMESTAMP WITH TIME ZONE NOT NULL,
    payment_method_filter VARCHAR(50),
    total_transactions BIGINT NOT NULL,
    decided_transactions BIGINT NOT NULL,
    approval_rate NUMERIC(7, 2) NOT NULL,
    decline_rate NUMERIC(7, 2) NOT NULL,
    approved_volume NUMERIC(19, 2) NOT NULL,
    health_status VARCHAR(20) NOT NULL,
    executive_summary VARCHAR(1000) NOT NULL,
    key_findings JSONB NOT NULL,
    detected_risks JSONB NOT NULL,
    recommendations JSONB NOT NULL,
    metrics_snapshot JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_payment_intelligence_reports PRIMARY KEY (id),
    CONSTRAINT chk_payment_intelligence_period CHECK (period_start < period_end),
    CONSTRAINT chk_payment_intelligence_total_transactions CHECK (total_transactions >= 0),
    CONSTRAINT chk_payment_intelligence_decided_transactions CHECK (decided_transactions >= 0),
    CONSTRAINT chk_payment_intelligence_approval_rate CHECK (approval_rate >= 0 AND approval_rate <= 100),
    CONSTRAINT chk_payment_intelligence_decline_rate CHECK (decline_rate >= 0 AND decline_rate <= 100),
    CONSTRAINT chk_payment_intelligence_approved_volume CHECK (approved_volume >= 0),
    CONSTRAINT chk_payment_intelligence_health_status CHECK (health_status IN ('HEALTHY', 'ATTENTION', 'CRITICAL'))
);

CREATE INDEX idx_payment_intelligence_reports_created_at ON payment_intelligence_reports (created_at DESC);
CREATE INDEX idx_payment_intelligence_reports_period ON payment_intelligence_reports (period_start, period_end);
CREATE INDEX idx_payment_intelligence_reports_health_status ON payment_intelligence_reports (health_status);
