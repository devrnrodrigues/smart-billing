package com.devrenanrodrigues.smartbillingai.intelligence.repository;

import com.devrenanrodrigues.smartbillingai.intelligence.entity.PaymentIntelligenceReport;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentIntelligenceReportRepository extends JpaRepository<PaymentIntelligenceReport, UUID> {

    @Override
    List<PaymentIntelligenceReport> findAll(Sort sort);
}
