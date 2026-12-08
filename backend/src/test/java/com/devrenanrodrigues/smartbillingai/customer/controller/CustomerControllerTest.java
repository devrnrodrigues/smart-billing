package com.devrenanrodrigues.smartbillingai.customer.controller;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.dto.CreateCustomerRequest;
import com.devrenanrodrigues.smartbillingai.customer.dto.CustomerResponse;
import com.devrenanrodrigues.smartbillingai.customer.dto.UpdateCustomerRequest;
import com.devrenanrodrigues.smartbillingai.customer.service.CustomerService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@WebMvcTest(CustomerController.class)
class CustomerControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CustomerService customerService;

    @Test
    void shouldCreateCustomerAndReturnCreated() throws Exception {
        UUID customerId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        CreateCustomerRequest request = new CreateCustomerRequest(
                "Maria Oliveira",
                "maria.oliveira@empresa.com.br",
                "12345678901"
        );
        CustomerResponse response = new CustomerResponse(
                customerId,
                "Maria Oliveira",
                "maria.oliveira@empresa.com.br",
                "12345678901",
                now,
                now
        );

        when(customerService.create(any(CreateCustomerRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/customers/" + customerId)))
                .andExpect(jsonPath("$.id").value(customerId.toString()))
                .andExpect(jsonPath("$.name").value("Maria Oliveira"))
                .andExpect(jsonPath("$.email").value("maria.oliveira@empresa.com.br"))
                .andExpect(jsonPath("$.documentNumber").value("12345678901"));
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestHasBlankFields() throws Exception {
        CreateCustomerRequest request = new CreateCustomerRequest("", "", "");

        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Dados inválidos na requisição."))
                .andExpect(jsonPath("$.path").value("/api/customers"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(3)))
                .andExpect(jsonPath("$.fieldErrors[*].field", containsInAnyOrder("name", "email", "documentNumber")))
                .andExpect(jsonPath("$.fieldErrors[*].message", containsInAnyOrder(
                        "O nome do cliente é obrigatório.",
                        "O e-mail do cliente é obrigatório.",
                        "O número do documento é obrigatório."
                )));

        verifyNoInteractions(customerService);
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestHasInvalidEmail() throws Exception {
        CreateCustomerRequest request = new CreateCustomerRequest(
                "Maria Oliveira",
                "email-invalido",
                "12345678901"
        );

        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Dados inválidos na requisição."))
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("Informe um endereço de e-mail válido."));

        verifyNoInteractions(customerService);
    }

    @Test
    void shouldReturnBadRequestWhenCreateRequestExceedsMaximumFieldLength() throws Exception {
        String longName = "a".repeat(256);
        String longEmail = "a".repeat(245) + "@empresa.com";
        String longDocument = "1".repeat(51);
        CreateCustomerRequest request = new CreateCustomerRequest(longName, longEmail, longDocument);

        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Dados inválidos na requisição."))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItems("name", "email", "documentNumber")))
                .andExpect(jsonPath("$.fieldErrors[*].message", hasItems(
                        "O nome do cliente deve ter no máximo 255 caracteres.",
                        "O e-mail do cliente deve ter no máximo 255 caracteres.",
                        "O número do documento deve ter no máximo 50 caracteres."
                )));

        verifyNoInteractions(customerService);
    }

    @Test
    void shouldReturnBadRequestWhenRequestBodyIsMalformedJson() throws Exception {
        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"Maria\" "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Corpo da requisição inválido ou malformado."))
                .andExpect(jsonPath("$.path").value("/api/customers"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(0)));

        verifyNoInteractions(customerService);
    }

    @Test
    void shouldReturnConflictWhenCreateCustomerThrowsConflictException() throws Exception {
        CreateCustomerRequest request = new CreateCustomerRequest(
                "Maria Oliveira",
                "maria@empresa.com.br",
                "12345678901"
        );

        when(customerService.create(any(CreateCustomerRequest.class)))
                .thenThrow(new ConflictException("Já existe um cliente cadastrado com este e-mail."));

        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Já existe um cliente cadastrado com este e-mail."))
                .andExpect(jsonPath("$.path").value("/api/customers"));
    }

    @Test
    void shouldReturnListOfCustomers() throws Exception {
        OffsetDateTime now = OffsetDateTime.now();
        CustomerResponse first = new CustomerResponse(
                UUID.randomUUID(),
                "Ana Silva",
                "ana@empresa.com.br",
                "11111111111",
                now,
                now
        );
        CustomerResponse second = new CustomerResponse(
                UUID.randomUUID(),
                "Bruno Costa",
                "bruno@empresa.com.br",
                "22222222222",
                now,
                now
        );

        when(customerService.findAll()).thenReturn(List.of(first, second));

        mockMvc.perform(get("/api/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Ana Silva"))
                .andExpect(jsonPath("$[1].name").value("Bruno Costa"));
    }

    @Test
    void shouldReturnCustomerById() throws Exception {
        UUID customerId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        CustomerResponse response = new CustomerResponse(
                customerId,
                "Ana Silva",
                "ana@empresa.com.br",
                "11111111111",
                now,
                now
        );

        when(customerService.findById(customerId)).thenReturn(response);

        mockMvc.perform(get("/api/customers/{id}", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(customerId.toString()))
                .andExpect(jsonPath("$.name").value("Ana Silva"))
                .andExpect(jsonPath("$.email").value("ana@empresa.com.br"))
                .andExpect(jsonPath("$.documentNumber").value("11111111111"));
    }

    @Test
    void shouldReturnNotFoundWhenCustomerDoesNotExist() throws Exception {
        UUID customerId = UUID.randomUUID();

        when(customerService.findById(customerId))
                .thenThrow(new ResourceNotFoundException("Cliente não encontrado."));

        mockMvc.perform(get("/api/customers/{id}", customerId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Cliente não encontrado."))
                .andExpect(jsonPath("$.path").value("/api/customers/" + customerId));
    }

    @Test
    void shouldReturnBadRequestWhenIdPathVariableIsNotAValidUuid() throws Exception {
        mockMvc.perform(get("/api/customers/{id}", "invalid-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("O parâmetro 'id' deve ser um UUID válido."))
                .andExpect(jsonPath("$.path").value("/api/customers/invalid-uuid"));

        verifyNoInteractions(customerService);
    }

    @Test
    void shouldUpdateCustomerAndReturnOk() throws Exception {
        UUID customerId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        UpdateCustomerRequest request = new UpdateCustomerRequest(
                "Maria Oliveira Santos",
                "maria.santos@empresa.com.br",
                "12345678901"
        );
        CustomerResponse response = new CustomerResponse(
                customerId,
                "Maria Oliveira Santos",
                "maria.santos@empresa.com.br",
                "12345678901",
                now,
                now
        );

        when(customerService.update(eq(customerId), any(UpdateCustomerRequest.class))).thenReturn(response);

        mockMvc.perform(put("/api/customers/{id}", customerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(customerId.toString()))
                .andExpect(jsonPath("$.name").value("Maria Oliveira Santos"))
                .andExpect(jsonPath("$.email").value("maria.santos@empresa.com.br"))
                .andExpect(jsonPath("$.documentNumber").value("12345678901"));
    }

    @Test
    void shouldReturnBadRequestWhenUpdateRequestIsInvalid() throws Exception {
        UUID customerId = UUID.randomUUID();
        UpdateCustomerRequest request = new UpdateCustomerRequest("", "invalido", "");

        mockMvc.perform(put("/api/customers/{id}", customerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Dados inválidos na requisição."))
                .andExpect(jsonPath("$.fieldErrors", hasSize(3)))
                .andExpect(jsonPath("$.fieldErrors[*].field", containsInAnyOrder("name", "email", "documentNumber")));

        verifyNoInteractions(customerService);
    }

    @Test
    void shouldReturnNotFoundWhenUpdatingNonExistentCustomer() throws Exception {
        UUID customerId = UUID.randomUUID();
        UpdateCustomerRequest request = new UpdateCustomerRequest(
                "Maria Oliveira",
                "maria@empresa.com.br",
                "12345678901"
        );

        when(customerService.update(eq(customerId), any(UpdateCustomerRequest.class)))
                .thenThrow(new ResourceNotFoundException("Cliente não encontrado."));

        mockMvc.perform(put("/api/customers/{id}", customerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Cliente não encontrado."));
    }

    @Test
    void shouldReturnConflictWhenUpdatingCustomerWithDuplicateDocument() throws Exception {
        UUID customerId = UUID.randomUUID();
        UpdateCustomerRequest request = new UpdateCustomerRequest(
                "Maria Oliveira",
                "maria@empresa.com.br",
                "12345678901"
        );

        when(customerService.update(eq(customerId), any(UpdateCustomerRequest.class)))
                .thenThrow(new ConflictException("Já existe um cliente cadastrado com este número de documento."));

        mockMvc.perform(put("/api/customers/{id}", customerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Já existe um cliente cadastrado com este número de documento."));
    }

    @Test
    void shouldDeleteCustomerAndReturnNoContent() throws Exception {
        UUID customerId = UUID.randomUUID();
        doNothing().when(customerService).delete(customerId);

        mockMvc.perform(delete("/api/customers/{id}", customerId))
                .andExpect(status().isNoContent());

        verify(customerService).delete(customerId);
    }

    @Test
    void shouldReturnNotFoundWhenDeletingNonExistentCustomer() throws Exception {
        UUID customerId = UUID.randomUUID();
        doThrow(new ResourceNotFoundException("Cliente não encontrado."))
                .when(customerService).delete(customerId);

        mockMvc.perform(delete("/api/customers/{id}", customerId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Cliente não encontrado."));
    }

    @Test
    void shouldReturnConflictWhenDeletingCustomerWithLinkedInvoices() throws Exception {
        UUID customerId = UUID.randomUUID();
        doThrow(new ConflictException("Não é possível excluir o cliente pois existem faturas vinculadas a ele."))
                .when(customerService).delete(customerId);

        mockMvc.perform(delete("/api/customers/{id}", customerId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Não é possível excluir o cliente pois existem faturas vinculadas a ele."));
    }

    @Test
    void shouldReturnConflictWhenDataIntegrityViolationOccursOnEmailConstraint() throws Exception {
        CreateCustomerRequest request = new CreateCustomerRequest(
                "Maria Oliveira",
                "maria@empresa.com.br",
                "12345678901"
        );

        when(customerService.create(any(CreateCustomerRequest.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key violates unique constraint uq_customers_email"));

        mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Já existe um cliente cadastrado com este e-mail."));
    }

    @Test
    void shouldReturnInternalServerErrorWhenUnexpectedExceptionOccurs() throws Exception {
        when(customerService.findAll()).thenThrow(new RuntimeException("Erro inesperado no banco"));

        mockMvc.perform(get("/api/customers"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("Ocorreu um erro interno inesperado."))
                .andExpect(jsonPath("$.path").value("/api/customers"));
    }
}
