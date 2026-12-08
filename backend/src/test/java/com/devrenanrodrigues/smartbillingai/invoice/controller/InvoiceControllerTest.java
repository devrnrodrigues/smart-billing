package com.devrenanrodrigues.smartbillingai.invoice.controller;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.invoice.dto.CreateInvoiceRequest;
import com.devrenanrodrigues.smartbillingai.invoice.dto.InvoiceResponse;
import com.devrenanrodrigues.smartbillingai.invoice.dto.UpdateInvoiceRequest;
import com.devrenanrodrigues.smartbillingai.invoice.entity.InvoiceStatus;
import com.devrenanrodrigues.smartbillingai.invoice.service.InvoiceService;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@WebMvcTest(InvoiceController.class)
class InvoiceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private InvoiceService invoiceService;

    @Test
    void shouldCreateInvoiceAndReturnCreated() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        OffsetDateTime dueDate = OffsetDateTime.of(2026, 12, 31, 23, 59, 59, 0, ZoneOffset.ofHours(-3));
        OffsetDateTime now = OffsetDateTime.now();
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                customerId,
                new BigDecimal("499.90"),
                dueDate,
                "Mensalidade corporativa"
        );
        InvoiceResponse response = new InvoiceResponse(
                invoiceId,
                customerId,
                "Maria Oliveira",
                new BigDecimal("499.90"),
                dueDate,
                InvoiceStatus.PENDING,
                "Mensalidade corporativa",
                now,
                now
        );

        when(invoiceService.create(any(CreateInvoiceRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/invoices")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/invoices/" + invoiceId)))
                .andExpect(jsonPath("$.id").value(invoiceId.toString()))
                .andExpect(jsonPath("$.customerId").value(customerId.toString()))
                .andExpect(jsonPath("$.customerName").value("Maria Oliveira"))
                .andExpect(jsonPath("$.amount").value(499.90))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.description").value("Mensalidade corporativa"));
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestHasMissingRequiredFields() throws Exception {
        CreateInvoiceRequest request = new CreateInvoiceRequest(null, null, null, null);

        mockMvc.perform(post("/api/invoices")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Dados inválidos na requisição."))
                .andExpect(jsonPath("$.path").value("/api/invoices"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(3)))
                .andExpect(jsonPath("$.fieldErrors[*].field", containsInAnyOrder("customerId", "amount", "dueDate")))
                .andExpect(jsonPath("$.fieldErrors[*].message", containsInAnyOrder(
                        "O cliente é obrigatório.",
                        "O valor da fatura é obrigatório.",
                        "A data de vencimento é obrigatória."
                )));

        verifyNoInteractions(invoiceService);
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestHasNonPositiveAmount() throws Exception {
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                UUID.randomUUID(),
                BigDecimal.ZERO,
                OffsetDateTime.now().plusDays(10),
                "Fatura com valor zero"
        );

        mockMvc.perform(post("/api/invoices")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("amount"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("O valor da fatura deve ser maior que zero."));

        verifyNoInteractions(invoiceService);
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestHasInvalidDecimalScale() throws Exception {
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                UUID.randomUUID(),
                new BigDecimal("100.123"),
                OffsetDateTime.now().plusDays(10),
                "Fatura com três casas decimais"
        );

        mockMvc.perform(post("/api/invoices")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("amount"))
                .andExpect(jsonPath("$.fieldErrors[0].message")
                        .value("O valor da fatura deve ter no máximo 17 dígitos inteiros e 2 casas decimais."));

        verifyNoInteractions(invoiceService);
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestHasTooLongDescription() throws Exception {
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                UUID.randomUUID(),
                new BigDecimal("100.00"),
                OffsetDateTime.now().plusDays(10),
                "a".repeat(1001)
        );

        mockMvc.perform(post("/api/invoices")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("description"))
                .andExpect(jsonPath("$.fieldErrors[0].message")
                        .value("A descrição da fatura deve ter no máximo 1000 caracteres."));

        verifyNoInteractions(invoiceService);
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestHasMalformedJson() throws Exception {
        mockMvc.perform(post("/api/invoices")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"amount\": \"invalido\" "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Corpo da requisição inválido ou malformado."))
                .andExpect(jsonPath("$.path").value("/api/invoices"));

        verifyNoInteractions(invoiceService);
    }

    @Test
    void shouldReturnNotFoundWhenCreatingInvoiceForNonExistentCustomer() throws Exception {
        CreateInvoiceRequest request = new CreateInvoiceRequest(
                UUID.randomUUID(),
                new BigDecimal("100.00"),
                OffsetDateTime.now().plusDays(10),
                "Mensalidade"
        );

        when(invoiceService.create(any(CreateInvoiceRequest.class)))
                .thenThrow(new ResourceNotFoundException("Cliente não encontrado."));

        mockMvc.perform(post("/api/invoices")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Cliente não encontrado."));
    }

    @Test
    void shouldReturnAllInvoices() throws Exception {
        InvoiceResponse first = buildResponse(UUID.randomUUID(), UUID.randomUUID(), InvoiceStatus.PENDING);
        InvoiceResponse second = buildResponse(UUID.randomUUID(), UUID.randomUUID(), InvoiceStatus.PAID);

        when(invoiceService.findAll()).thenReturn(List.of(first, second));

        mockMvc.perform(get("/api/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[1].status").value("PAID"));
    }

    @Test
    void shouldReturnInvoiceById() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        InvoiceResponse response = buildResponse(invoiceId, customerId, InvoiceStatus.PENDING);

        when(invoiceService.findById(invoiceId)).thenReturn(response);

        mockMvc.perform(get("/api/invoices/{id}", invoiceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(invoiceId.toString()))
                .andExpect(jsonPath("$.customerId").value(customerId.toString()))
                .andExpect(jsonPath("$.customerName").value("Maria Oliveira"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void shouldReturnNotFoundWhenInvoiceDoesNotExist() throws Exception {
        UUID invoiceId = UUID.randomUUID();

        when(invoiceService.findById(invoiceId))
                .thenThrow(new ResourceNotFoundException("Fatura não encontrada."));

        mockMvc.perform(get("/api/invoices/{id}", invoiceId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Fatura não encontrada."))
                .andExpect(jsonPath("$.path").value("/api/invoices/" + invoiceId));
    }

    @Test
    void shouldReturnBadRequestWhenInvoiceIdIsNotAValidUuid() throws Exception {
        mockMvc.perform(get("/api/invoices/{id}", "invalid-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("O parâmetro 'id' deve ser um UUID válido."));

        verifyNoInteractions(invoiceService);
    }

    @Test
    void shouldReturnInvoicesByCustomerId() throws Exception {
        UUID customerId = UUID.randomUUID();
        InvoiceResponse response = buildResponse(UUID.randomUUID(), customerId, InvoiceStatus.PENDING);

        when(invoiceService.findByCustomerId(customerId)).thenReturn(List.of(response));

        mockMvc.perform(get("/api/invoices/customer/{customerId}", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].customerId").value(customerId.toString()));
    }

    @Test
    void shouldReturnNotFoundWhenListingInvoicesForNonExistentCustomer() throws Exception {
        UUID customerId = UUID.randomUUID();

        when(invoiceService.findByCustomerId(customerId))
                .thenThrow(new ResourceNotFoundException("Cliente não encontrado."));

        mockMvc.perform(get("/api/invoices/customer/{customerId}", customerId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Cliente não encontrado."));
    }

    @Test
    void shouldReturnBadRequestWhenCustomerIdIsNotAValidUuid() throws Exception {
        mockMvc.perform(get("/api/invoices/customer/{customerId}", "invalid-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("O parâmetro 'customerId' deve ser um UUID válido."));

        verifyNoInteractions(invoiceService);
    }

    @Test
    void shouldUpdateInvoiceAndReturnOk() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        OffsetDateTime dueDate = OffsetDateTime.of(2027, 1, 10, 23, 59, 59, 0, ZoneOffset.ofHours(-3));
        OffsetDateTime now = OffsetDateTime.now();
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(
                new BigDecimal("549.90"),
                dueDate,
                "Mensalidade atualizada"
        );
        InvoiceResponse response = new InvoiceResponse(
                invoiceId,
                customerId,
                "Maria Oliveira",
                new BigDecimal("549.90"),
                dueDate,
                InvoiceStatus.PENDING,
                "Mensalidade atualizada",
                now,
                now
        );

        when(invoiceService.update(eq(invoiceId), any(UpdateInvoiceRequest.class))).thenReturn(response);

        mockMvc.perform(put("/api/invoices/{id}", invoiceId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(invoiceId.toString()))
                .andExpect(jsonPath("$.amount").value(549.90))
                .andExpect(jsonPath("$.description").value("Mensalidade atualizada"));
    }

    @Test
    void shouldReturnBadRequestWhenUpdateRequestIsInvalid() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(new BigDecimal("-5.00"), null, "Descrição");

        mockMvc.perform(put("/api/invoices/{id}", invoiceId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Dados inválidos na requisição."))
                .andExpect(jsonPath("$.fieldErrors", hasSize(2)))
                .andExpect(jsonPath("$.fieldErrors[*].field", containsInAnyOrder("amount", "dueDate")));

        verifyNoInteractions(invoiceService);
    }

    @Test
    void shouldReturnNotFoundWhenUpdatingNonExistentInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(
                new BigDecimal("200.00"),
                OffsetDateTime.now().plusDays(10),
                "Fatura"
        );

        when(invoiceService.update(eq(invoiceId), any(UpdateInvoiceRequest.class)))
                .thenThrow(new ResourceNotFoundException("Fatura não encontrada."));

        mockMvc.perform(put("/api/invoices/{id}", invoiceId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Fatura não encontrada."));
    }

    @Test
    void shouldReturnConflictWhenUpdatingCancelledInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(
                new BigDecimal("200.00"),
                OffsetDateTime.now().plusDays(10),
                "Fatura"
        );

        when(invoiceService.update(eq(invoiceId), any(UpdateInvoiceRequest.class)))
                .thenThrow(new ConflictException("Não é possível atualizar uma fatura cancelada."));

        mockMvc.perform(put("/api/invoices/{id}", invoiceId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Não é possível atualizar uma fatura cancelada."));
    }

    @Test
    void shouldReturnConflictWhenUpdatingPaidInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        UpdateInvoiceRequest request = new UpdateInvoiceRequest(
                new BigDecimal("200.00"),
                OffsetDateTime.now().plusDays(10),
                "Fatura"
        );

        when(invoiceService.update(eq(invoiceId), any(UpdateInvoiceRequest.class)))
                .thenThrow(new ConflictException("Não é possível atualizar uma fatura já paga."));

        mockMvc.perform(put("/api/invoices/{id}", invoiceId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Não é possível atualizar uma fatura já paga."));
    }

    @Test
    void shouldCancelInvoiceAndReturnOk() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        InvoiceResponse response = buildResponse(invoiceId, customerId, InvoiceStatus.CANCELLED);

        when(invoiceService.cancel(invoiceId)).thenReturn(response);

        mockMvc.perform(patch("/api/invoices/{id}/cancel", invoiceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(invoiceId.toString()))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void shouldReturnNotFoundWhenCancellingNonExistentInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();

        when(invoiceService.cancel(invoiceId))
                .thenThrow(new ResourceNotFoundException("Fatura não encontrada."));

        mockMvc.perform(patch("/api/invoices/{id}/cancel", invoiceId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Fatura não encontrada."));
    }

    @Test
    void shouldReturnConflictWhenCancellingPaidInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();

        when(invoiceService.cancel(invoiceId))
                .thenThrow(new ConflictException("Não é possível cancelar uma fatura já paga."));

        mockMvc.perform(patch("/api/invoices/{id}/cancel", invoiceId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Não é possível cancelar uma fatura já paga."));
    }

    @Test
    void shouldReturnConflictWhenCancellingAlreadyCancelledInvoice() throws Exception {
        UUID invoiceId = UUID.randomUUID();

        when(invoiceService.cancel(invoiceId))
                .thenThrow(new ConflictException("A fatura já está cancelada."));

        mockMvc.perform(patch("/api/invoices/{id}/cancel", invoiceId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("A fatura já está cancelada."));
    }

    @Test
    void shouldReturnBadRequestWhenCancelIdIsNotAValidUuid() throws Exception {
        mockMvc.perform(patch("/api/invoices/{id}/cancel", "invalid-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("O parâmetro 'id' deve ser um UUID válido."));

        verifyNoInteractions(invoiceService);
    }

    private InvoiceResponse buildResponse(UUID invoiceId, UUID customerId, InvoiceStatus status) {
        OffsetDateTime now = OffsetDateTime.now();
        return new InvoiceResponse(
                invoiceId,
                customerId,
                "Maria Oliveira",
                new BigDecimal("499.90"),
                now.plusDays(10),
                status,
                "Mensalidade",
                now,
                now
        );
    }
}
