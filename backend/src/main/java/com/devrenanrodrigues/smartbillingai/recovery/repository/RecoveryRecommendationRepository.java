package com.devrenanrodrigues.smartbillingai.recovery.repository;

import com.devrenanrodrigues.smartbillingai.recovery.entity.RecoveryRecommendation;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecoveryRecommendationRepository extends JpaRepository<RecoveryRecommendation, UUID> {

    @Override
    @EntityGraph(attributePaths = {"invoice", "invoice.customer"})
    Optional<RecoveryRecommendation> findById(UUID id);

    @Override
    @EntityGraph(attributePaths = {"invoice", "invoice.customer"})
    List<RecoveryRecommendation> findAll(Sort sort);

    @EntityGraph(attributePaths = {"invoice", "invoice.customer"})
    List<RecoveryRecommendation> findByInvoiceIdOrderByCreatedAtDesc(UUID invoiceId);
}
