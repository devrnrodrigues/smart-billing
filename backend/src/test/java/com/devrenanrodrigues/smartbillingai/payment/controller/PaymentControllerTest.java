package com.devrenanrodrigues.smartbillingai.payment.controller;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.payment.dto.CreatePaymentRequest;
import com.devrenanrodrigues.smartbillingai.payment.dto.PaymentResponse;
import com.devrenanrodrigues.smartbillingai.payment.dto.PaymentSimulationResult;
import com.devrenanrodrigues.smartbillingai.payment.dto.SimulatePaymentRequest;
import com.devrenanrodrigues.smartbillingai.payment.entity.PaymentStatus;
import com.devrenanrodrigues.smartbillingai.payment.service.PaymentService;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@WebMvcTest(PaymentController.class)
class PaymentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PaymentService paymentService;

    @Test
    void shouldCreatePaymentAndReturnCreated() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        CreatePaymentRequest request = new CreatePaymentRequest(invoiceId, new BigDecimal("250.00"), "PIX");
        PaymentResponse response = buildResponse(paymentId, invoiceId, new BigDecimal("250.00"), PaymentStatus.PENDING);

        when(paymentService.create(any(CreatePaymentRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/payments/" + paymentId)))
                .andExpect(jsonPath("$.id").value(paymentId.toString()))
                .andExpect(jsonPath("$.invoiceId").value(invoiceId.toString()))
                .andExpect(jsonPath("$.amount").value(250.00))
                .andExpect(jsonPath("$.paymentMethod").value("PIX"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestHasMissingFields() throws Exception {
        CreatePaymentRequest request = new CreatePaymentRequest(null, null, "");

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Dados inválidos na requisição."))
                .andExpect(jsonPath("$.fieldErrors", hasSize(3)))
                .andExpect(jsonPath("$.fieldErrors[*].field", containsInAnyOrder("invoiceId", "amount", "paymentMethod")))
                .andExpect(jsonPath("$.fieldErrors[*].message", containsInAnyOrder(
                        "A fatura é obrigatória.",
                        "O valor do pagamento é obrigatório.",
                        "O método de pagamento é obrigatório."
                )));

        verifyNoInteractions(paymentService);
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestHasNonPositiveAmount() throws Exception {
        CreatePaymentRequest request = new CreatePaymentRequest(UUID.randomUUID(), BigDecimal.ZERO, "PIX");

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("amount"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("O valor do pagamento deve ser maior que zero."));

        verifyNoInteractions(paymentService);
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestHasTooLongPaymentMethod() throws Exception {
        CreatePaymentRequest request = new CreatePaymentRequest(
                UUID.randomUUID(),
                new BigDecimal("100.00"),
                "A".repeat(51)
        );

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("paymentMethod"))
                .andExpect(jsonPath("$.fieldErrors[0].message")
                        .value("O método de pagamento deve ter no máximo 50 caracteres."));

        verifyNoInteractions(paymentService);
    }

    @Test
    void shouldReturnNotFoundWhenCreatingPaymentForNonExistentInvoice() throws Exception {
        CreatePaymentRequest request = new CreatePaymentRequest(UUID.randomUUID(), new BigDecimal("100.00"), "PIX");

        when(paymentService.create(any(CreatePaymentRequest.class)))
                .thenThrow(new ResourceNotFoundException("Fatura não encontrada."));

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Fatura não encontrada."));
    }

    @Test
    void shouldReturnConflictWhenCreatingPaymentForCancelledOrPaidInvoice() throws Exception {
        CreatePaymentRequest request = new CreatePaymentRequest(UUID.randomUUID(), new BigDecimal("100.00"), "PIX");

        when(paymentService.create(any(CreatePaymentRequest.class)))
                .thenThrow(new ConflictException("Não é possível registrar pagamento para uma fatura cancelada."));

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Não é possível registrar pagamento para uma fatura cancelada."));
    }

    @Test
    void shouldReturnAllPayments() throws Exception {
        PaymentResponse first = buildResponse(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("100.00"), PaymentStatus.PENDING);
        PaymentResponse second = buildResponse(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("200.00"), PaymentStatus.APPROVED);

        when(paymentService.findAll()).thenReturn(List.of(first, second));

        mockMvc.perform(get("/api/payments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[1].status").value("APPROVED"));
    }

    @Test
    void shouldReturnPaymentById() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        PaymentResponse response = buildResponse(paymentId, invoiceId, new BigDecimal("150.00"), PaymentStatus.PENDING);

        when(paymentService.findById(paymentId)).thenReturn(response);

        mockMvc.perform(get("/api/payments/{id}", paymentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(paymentId.toString()))
                .andExpect(jsonPath("$.invoiceId").value(invoiceId.toString()));
    }

    @Test
    void shouldReturnNotFoundWhenPaymentDoesNotExist() throws Exception {
        UUID paymentId = UUID.randomUUID();

        when(paymentService.findById(paymentId))
                .thenThrow(new ResourceNotFoundException("Pagamento não encontrado."));

        mockMvc.perform(get("/api/payments/{id}", paymentId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Pagamento não encontrado."));
    }

    @Test
    void shouldReturnBadRequestWhenPaymentIdIsInvalidUuid() throws Exception {
        mockMvc.perform(get("/api/payments/{id}", "invalid-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("O parâmetro 'id' deve ser um UUID válido."));

        verifyNoInteractions(paymentService);
    }

    @Test
    void shouldReturnPaymentsByInvoiceId() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        PaymentResponse response = buildResponse(UUID.randomUUID(), invoiceId, new BigDecimal("150.00"), PaymentStatus.APPROVED);

        when(paymentService.findByInvoiceId(invoiceId)).thenReturn(List.of(response));

        mockMvc.perform(get("/api/payments/invoice/{invoiceId}", invoiceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].invoiceId").value(invoiceId.toString()));
    }

    @Test
    void shouldReturnNotFoundWhenListingPaymentsForNonExistentInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();

        when(paymentService.findByInvoiceId(invoiceId))
                .thenThrow(new ResourceNotFoundException("Fatura não encontrada."));

        mockMvc.perform(get("/api/payments/invoice/{invoiceId}", invoiceId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Fatura não encontrada."));
    }

    @Test
    void shouldSimulatePaymentApprovalAndReturnOk() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        SimulatePaymentRequest request = new SimulatePaymentRequest(PaymentSimulationResult.APPROVED);
        PaymentResponse response = buildResponse(paymentId, invoiceId, new BigDecimal("250.00"), PaymentStatus.APPROVED);

        when(paymentService.simulate(eq(paymentId), any(SimulatePaymentRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/payments/{id}/simulate", paymentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(paymentId.toString()))
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void shouldSimulatePaymentDeclineAndReturnOk() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        SimulatePaymentRequest request = new SimulatePaymentRequest(PaymentSimulationResult.DECLINED);
        PaymentResponse response = buildResponse(paymentId, invoiceId, new BigDecimal("250.00"), PaymentStatus.DECLINED);

        when(paymentService.simulate(eq(paymentId), any(SimulatePaymentRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/payments/{id}/simulate", paymentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(paymentId.toString()))
                .andExpect(jsonPath("$.status").value("DECLINED"));
    }

    @Test
    void shouldReturnBadRequestWhenSimulationResultIsNull() throws Exception {
        UUID paymentId = UUID.randomUUID();

        mockMvc.perform(post("/api/payments/{id}/simulate", paymentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("result"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("O resultado da simulação é obrigatório."));

        verifyNoInteractions(paymentService);
    }

    @Test
    void shouldReturnBadRequestWhenSimulationResultIsInvalidEnumValue() throws Exception {
        UUID paymentId = UUID.randomUUID();

        mockMvc.perform(post("/api/payments/{id}/simulate", paymentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"result\":\"REFUNDED\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Corpo da requisição inválido ou malformado."));

        verifyNoInteractions(paymentService);
    }

    @Test
    void shouldReturnConflictWhenSimulatingAlreadyProcessedPayment() throws Exception {
        UUID paymentId = UUID.randomUUID();
        SimulatePaymentRequest request = new SimulatePaymentRequest(PaymentSimulationResult.APPROVED);

        when(paymentService.simulate(eq(paymentId), any(SimulatePaymentRequest.class)))
                .thenThrow(new ConflictException("Apenas pagamentos pendentes podem ser simulados."));

        mockMvc.perform(post("/api/payments/{id}/simulate", paymentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Apenas pagamentos pendentes podem ser simulados."));
    }

    private PaymentResponse buildResponse(UUID id, UUID invoiceId, BigDecimal amount, PaymentStatus status) {
        OffsetDateTime now = OffsetDateTime.now();
        return new PaymentResponse(id, invoiceId, amount, "PIX", status, now, now);
    }
}
