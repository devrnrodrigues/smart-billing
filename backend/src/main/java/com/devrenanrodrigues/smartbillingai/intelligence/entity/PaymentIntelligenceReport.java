package com.devrenanrodrigues.smartbillingai.intelligence.entity;

import com.devrenanrodrigues.smartbillingai.ai.tool.PaymentAnalyticsContext;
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
@Table(name = "payment_intelligence_reports")
public class PaymentIntelligenceReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "period_start", nullable = false)
    private OffsetDateTime periodStart;

    @Column(name = "period_end", nullable = false)
    private OffsetDateTime periodEnd;

    @Column(name = "payment_method_filter", length = 50)
    private String paymentMethodFilter;

    @Column(name = "total_transactions", nullable = false)
    private long totalTransactions;

    @Column(name = "decided_transactions", nullable = false)
    private long decidedTransactions;

    @Column(name = "approval_rate", nullable = false, precision = 7, scale = 2)
    private BigDecimal approvalRate;

    @Column(name = "decline_rate", nullable = false, precision = 7, scale = 2)
    private BigDecimal declineRate;

    @Column(name = "approved_volume", nullable = false, precision = 19, scale = 2)
    private BigDecimal approvedVolume;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status", nullable = false, length = 20)
    private PaymentHealthStatus healthStatus;

    @Column(name = "executive_summary", nullable = false, length = 1000)
    private String executiveSummary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "key_findings", nullable = false, columnDefinition = "jsonb")
    private List<String> keyFindings;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "detected_risks", nullable = false, columnDefinition = "jsonb")
    private List<String> detectedRisks;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recommendations", nullable = false, columnDefinition = "jsonb")
    private List<String> recommendations;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metrics_snapshot", nullable = false, columnDefinition = "jsonb")
    private PaymentAnalyticsContext metricsSnapshot;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public PaymentIntelligenceReport() {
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

    public OffsetDateTime getPeriodStart() {
        return periodStart;
    }

    public void setPeriodStart(OffsetDateTime periodStart) {
        this.periodStart = periodStart;
    }

    public OffsetDateTime getPeriodEnd() {
        return periodEnd;
    }

    public void setPeriodEnd(OffsetDateTime periodEnd) {
        this.periodEnd = periodEnd;
    }

    public String getPaymentMethodFilter() {
        return paymentMethodFilter;
    }

    public void setPaymentMethodFilter(String paymentMethodFilter) {
        this.paymentMethodFilter = paymentMethodFilter;
    }

    public long getTotalTransactions() {
        return totalTransactions;
    }

    public void setTotalTransactions(long totalTransactions) {
        this.totalTransactions = totalTransactions;
    }

    public long getDecidedTransactions() {
        return decidedTransactions;
    }

    public void setDecidedTransactions(long decidedTransactions) {
        this.decidedTransactions = decidedTransactions;
    }

    public BigDecimal getApprovalRate() {
        return approvalRate;
    }

    public void setApprovalRate(BigDecimal approvalRate) {
        this.approvalRate = approvalRate;
    }

    public BigDecimal getDeclineRate() {
        return declineRate;
    }

    public void setDeclineRate(BigDecimal declineRate) {
        this.declineRate = declineRate;
    }

    public BigDecimal getApprovedVolume() {
        return approvedVolume;
    }

    public void setApprovedVolume(BigDecimal approvedVolume) {
        this.approvedVolume = approvedVolume;
    }

    public PaymentHealthStatus getHealthStatus() {
        return healthStatus;
    }

    public void setHealthStatus(PaymentHealthStatus healthStatus) {
        this.healthStatus = healthStatus;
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

    public List<String> getDetectedRisks() {
        return detectedRisks;
    }

    public void setDetectedRisks(List<String> detectedRisks) {
        this.detectedRisks = detectedRisks != null ? List.copyOf(detectedRisks) : List.of();
    }

    public List<String> getRecommendations() {
        return recommendations;
    }

    public void setRecommendations(List<String> recommendations) {
        this.recommendations = recommendations != null ? List.copyOf(recommendations) : List.of();
    }

    public PaymentAnalyticsContext getMetricsSnapshot() {
        return metricsSnapshot;
    }

    public void setMetricsSnapshot(PaymentAnalyticsContext metricsSnapshot) {
        this.metricsSnapshot = metricsSnapshot;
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
        if (!(o instanceof PaymentIntelligenceReport other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
