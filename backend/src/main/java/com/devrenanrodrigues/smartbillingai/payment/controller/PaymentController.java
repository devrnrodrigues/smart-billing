package com.devrenanrodrigues.smartbillingai.payment.controller;

import com.devrenanrodrigues.smartbillingai.payment.dto.CreatePaymentRequest;
import com.devrenanrodrigues.smartbillingai.payment.dto.PaymentResponse;
import com.devrenanrodrigues.smartbillingai.payment.dto.SimulatePaymentRequest;
import com.devrenanrodrigues.smartbillingai.payment.service.PaymentService;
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
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    public ResponseEntity<PaymentResponse> create(@Valid @RequestBody CreatePaymentRequest request) {
        PaymentResponse createdPayment = paymentService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(createdPayment.id())
                .toUri();
        return ResponseEntity.created(location).body(createdPayment);
    }

    @GetMapping
    public ResponseEntity<List<PaymentResponse>> findAll() {
        return ResponseEntity.ok(paymentService.findAll());
    }

    @GetMapping("/{id}")
    public ResponseEntity<PaymentResponse> findById(@PathVariable UUID id) {
        return ResponseEntity.ok(paymentService.findById(id));
    }

    @GetMapping("/invoice/{invoiceId}")
    public ResponseEntity<List<PaymentResponse>> findByInvoiceId(@PathVariable UUID invoiceId) {
        return ResponseEntity.ok(paymentService.findByInvoiceId(invoiceId));
    }

    @PostMapping("/{id}/simulate")
    public ResponseEntity<PaymentResponse> simulate(
            @PathVariable UUID id,
            @Valid @RequestBody SimulatePaymentRequest request
    ) {
        return ResponseEntity.ok(paymentService.simulate(id, request));
    }
}
