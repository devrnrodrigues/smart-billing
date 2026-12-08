package com.devrenanrodrigues.smartbillingai.reconciliation.controller;

import com.devrenanrodrigues.smartbillingai.reconciliation.dto.ReconciliationReportResponse;
import com.devrenanrodrigues.smartbillingai.reconciliation.service.ReconciliationService;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/reconciliation")
public class ReconciliationController {

    private final ReconciliationService reconciliationService;

    public ReconciliationController(ReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @PostMapping("/run")
    public ResponseEntity<ReconciliationReportResponse> runReconciliation() {
        ReconciliationReportResponse response = reconciliationService.runReconciliation();
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/reconciliation/reports/{id}")
                .buildAndExpand(response.id())
                .toUri();
        return ResponseEntity.created(location).body(response);
    }

    @GetMapping("/reports")
    public ResponseEntity<List<ReconciliationReportResponse>> findAll() {
        return ResponseEntity.ok(reconciliationService.findAll());
    }

    @GetMapping("/reports/{id}")
    public ResponseEntity<ReconciliationReportResponse> findById(@PathVariable UUID id) {
        return ResponseEntity.ok(reconciliationService.findById(id));
    }
}
