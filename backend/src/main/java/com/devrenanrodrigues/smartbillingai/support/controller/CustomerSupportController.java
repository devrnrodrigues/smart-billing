package com.devrenanrodrigues.smartbillingai.support.controller;

import com.devrenanrodrigues.smartbillingai.support.dto.CreateSupportSessionRequest;
import com.devrenanrodrigues.smartbillingai.support.dto.CustomerSupportAnswerResponse;
import com.devrenanrodrigues.smartbillingai.support.dto.CustomerSupportQuestionRequest;
import com.devrenanrodrigues.smartbillingai.support.dto.SupportSessionResponse;
import com.devrenanrodrigues.smartbillingai.support.service.CustomerSupportService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/support")
public class CustomerSupportController {

    private final CustomerSupportService customerSupportService;

    public CustomerSupportController(CustomerSupportService customerSupportService) {
        this.customerSupportService = customerSupportService;
    }

    @PostMapping("/sessions")
    public ResponseEntity<SupportSessionResponse> createSession(
            HttpServletRequest httpRequest,
            @Valid @RequestBody CreateSupportSessionRequest request
    ) {
        SupportSessionResponse response = customerSupportService.createSession(httpRequest, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/questions")
    public ResponseEntity<CustomerSupportAnswerResponse> answerQuestion(
            HttpServletRequest httpRequest,
            @Valid @RequestBody CustomerSupportQuestionRequest request
    ) {
        return ResponseEntity.ok(customerSupportService.answerQuestion(httpRequest, request));
    }
}
