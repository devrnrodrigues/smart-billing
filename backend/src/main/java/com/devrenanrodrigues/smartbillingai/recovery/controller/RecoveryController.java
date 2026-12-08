package com.devrenanrodrigues.smartbillingai.recovery.controller;

import com.devrenanrodrigues.smartbillingai.recovery.dto.RecoveryRecommendationResponse;
import com.devrenanrodrigues.smartbillingai.recovery.service.RecoveryService;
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
@RequestMapping("/api/recovery")
public class RecoveryController {

    private final RecoveryService recoveryService;

    public RecoveryController(RecoveryService recoveryService) {
        this.recoveryService = recoveryService;
    }

    @PostMapping("/invoices/{invoiceId}/analyze")
    public ResponseEntity<RecoveryRecommendationResponse> analyzeInvoice(@PathVariable UUID invoiceId) {
        RecoveryRecommendationResponse response = recoveryService.analyzeInvoice(invoiceId);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/recovery/recommendations/{id}")
                .buildAndExpand(response.id())
                .toUri();
        return ResponseEntity.created(location).body(response);
    }

    @GetMapping("/recommendations")
    public ResponseEntity<List<RecoveryRecommendationResponse>> findAll() {
        return ResponseEntity.ok(recoveryService.findAll());
    }

    @GetMapping("/recommendations/{id}")
    public ResponseEntity<RecoveryRecommendationResponse> findById(@PathVariable UUID id) {
        return ResponseEntity.ok(recoveryService.findById(id));
    }

    @GetMapping("/invoices/{invoiceId}/recommendations")
    public ResponseEntity<List<RecoveryRecommendationResponse>> findByInvoiceId(@PathVariable UUID invoiceId) {
        return ResponseEntity.ok(recoveryService.findByInvoiceId(invoiceId));
    }
}
