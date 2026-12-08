package com.devrenanrodrigues.smartbillingai.reconciliation.repository;

import com.devrenanrodrigues.smartbillingai.reconciliation.entity.ReconciliationReport;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReconciliationReportRepository extends JpaRepository<ReconciliationReport, UUID> {

    @Override
    List<ReconciliationReport> findAll(Sort sort);
}
