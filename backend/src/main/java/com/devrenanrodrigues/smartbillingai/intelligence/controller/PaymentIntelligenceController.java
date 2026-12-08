package com.devrenanrodrigues.smartbillingai.intelligence.controller;

import com.devrenanrodrigues.smartbillingai.intelligence.dto.AnalyzePaymentIntelligenceRequest;
import com.devrenanrodrigues.smartbillingai.intelligence.dto.PaymentIntelligenceReportResponse;
import com.devrenanrodrigues.smartbillingai.intelligence.service.PaymentIntelligenceService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/payment-intelligence")
public class PaymentIntelligenceController {

    private final PaymentIntelligenceService paymentIntelligenceService;

    public PaymentIntelligenceController(PaymentIntelligenceService paymentIntelligenceService) {
        this.paymentIntelligenceService = paymentIntelligenceService;
    }

    @PostMapping("/analyze")
    public ResponseEntity<PaymentIntelligenceReportResponse> analyze(
            @Valid @RequestBody(required = false) AnalyzePaymentIntelligenceRequest request
    ) {
        PaymentIntelligenceReportResponse response = paymentIntelligenceService.analyze(request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/payment-intelligence/reports/{id}")
                .buildAndExpand(response.id())
                .toUri();
        return ResponseEntity.created(location).body(response);
    }

    @GetMapping("/reports")
    public ResponseEntity<List<PaymentIntelligenceReportResponse>> findAll() {
        return ResponseEntity.ok(paymentIntelligenceService.findAll());
    }

    @GetMapping("/reports/{id}")
    public ResponseEntity<PaymentIntelligenceReportResponse> findById(@PathVariable UUID id) {
        return ResponseEntity.ok(paymentIntelligenceService.findById(id));
    }
}
