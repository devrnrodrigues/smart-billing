package com.devrenanrodrigues.smartbillingai.reconciliation.entity;

import com.devrenanrodrigues.smartbillingai.ai.tool.ReconciliationContext;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "reconciliation_reports")
public class ReconciliationReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "total_invoices", nullable = false)
    private long totalInvoices;

    @Column(name = "reconciled_invoices", nullable = false)
    private long reconciledInvoices;

    @Column(name = "divergent_invoices", nullable = false)
    private long divergentInvoices;

    @Column(name = "total_divergences", nullable = false)
    private long totalDivergences;

    @Column(name = "total_billed_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal totalBilledAmount;

    @Column(name = "total_approved_paid_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal totalApprovedPaidAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "overall_status", nullable = false, length = 20)
    private ReconciliationStatus overallStatus;

    @Column(name = "executive_summary", nullable = false, length = 1000)
    private String executiveSummary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "key_findings", nullable = false, columnDefinition = "jsonb")
    private List<String> keyFindings;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recommended_actions", nullable = false, columnDefinition = "jsonb")
    private List<String> recommendedActions;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reconciliation_snapshot", nullable = false, columnDefinition = "jsonb")
    private ReconciliationContext reconciliationSnapshot;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public ReconciliationReport() {
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = OffsetDateTime.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public long getTotalInvoices() {
        return totalInvoices;
    }

    public void setTotalInvoices(long totalInvoices) {
        this.totalInvoices = totalInvoices;
    }

    public long getReconciledInvoices() {
        return reconciledInvoices;
    }

    public void setReconciledInvoices(long reconciledInvoices) {
        this.reconciledInvoices = reconciledInvoices;
    }

    public long getDivergentInvoices() {
        return divergentInvoices;
    }

    public void setDivergentInvoices(long divergentInvoices) {
        this.divergentInvoices = divergentInvoices;
    }

    public long getTotalDivergences() {
        return totalDivergences;
    }

    public void setTotalDivergences(long totalDivergences) {
        this.totalDivergences = totalDivergences;
    }

    public BigDecimal getTotalBilledAmount() {
        return totalBilledAmount;
    }

    public void setTotalBilledAmount(BigDecimal totalBilledAmount) {
        this.totalBilledAmount = totalBilledAmount;
    }

    public BigDecimal getTotalApprovedPaidAmount() {
        return totalApprovedPaidAmount;
    }

    public void setTotalApprovedPaidAmount(BigDecimal totalApprovedPaidAmount) {
        this.totalApprovedPaidAmount = totalApprovedPaidAmount;
    }

    public ReconciliationStatus getOverallStatus() {
        return overallStatus;
    }

    public void setOverallStatus(ReconciliationStatus overallStatus) {
        this.overallStatus = overallStatus;
    }

    public String getExecutiveSummary() {
        return executiveSummary;
    }

    public void setExecutiveSummary(String executiveSummary) {
        this.executiveSummary = executiveSummary;
    }

    public List<String> getKeyFindings() {
        return keyFindings;
    }

    public void setKeyFindings(List<String> keyFindings) {
        this.keyFindings = keyFindings != null ? List.copyOf(keyFindings) : List.of();
    }

    public List<String> getRecommendedActions() {
        return recommendedActions;
    }

    public void setRecommendedActions(List<String> recommendedActions) {
        this.recommendedActions = recommendedActions != null ? List.copyOf(recommendedActions) : List.of();
    }

    public ReconciliationContext getReconciliationSnapshot() {
        return reconciliationSnapshot;
    }

    public void setReconciliationSnapshot(ReconciliationContext reconciliationSnapshot) {
        this.reconciliationSnapshot = reconciliationSnapshot;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ReconciliationReport other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
