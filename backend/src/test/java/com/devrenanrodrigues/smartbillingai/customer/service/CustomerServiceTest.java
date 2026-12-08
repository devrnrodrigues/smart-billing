package com.devrenanrodrigues.smartbillingai.customer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.dto.CreateCustomerRequest;
import com.devrenanrodrigues.smartbillingai.customer.dto.CustomerResponse;
import com.devrenanrodrigues.smartbillingai.customer.dto.UpdateCustomerRequest;
import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @InjectMocks
    private CustomerService customerService;

    @Test
    void shouldCreateCustomerSuccessfullyAndNormalizeFields() {
        CreateCustomerRequest request = new CreateCustomerRequest(
                "  Maria Oliveira  ",
                "  MARIA.OLIVEIRA@EMPRESA.COM.BR  ",
                "  12345678901  "
        );
        UUID customerId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        when(customerRepository.existsByEmailIgnoreCase("maria.oliveira@empresa.com.br")).thenReturn(false);
        when(customerRepository.existsByDocumentNumber("12345678901")).thenReturn(false);
        when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> {
            Customer saved = invocation.getArgument(0);
            saved.setId(customerId);
            saved.setCreatedAt(now);
            saved.setUpdatedAt(now);
            return saved;
        });

        CustomerResponse response = customerService.create(request);

        ArgumentCaptor<Customer> captor = ArgumentCaptor.forClass(Customer.class);
        verify(customerRepository).save(captor.capture());

        Customer capturedCustomer = captor.getValue();
        assertThat(capturedCustomer.getName()).isEqualTo("Maria Oliveira");
        assertThat(capturedCustomer.getEmail()).isEqualTo("maria.oliveira@empresa.com.br");
        assertThat(capturedCustomer.getDocumentNumber()).isEqualTo("12345678901");

        assertThat(response.id()).isEqualTo(customerId);
        assertThat(response.name()).isEqualTo("Maria Oliveira");
        assertThat(response.email()).isEqualTo("maria.oliveira@empresa.com.br");
        assertThat(response.documentNumber()).isEqualTo("12345678901");
        assertThat(response.createdAt()).isEqualTo(now);
        assertThat(response.updatedAt()).isEqualTo(now);
    }

    @Test
    void shouldThrowConflictExceptionWhenCreatingCustomerWithDuplicateEmail() {
        CreateCustomerRequest request = new CreateCustomerRequest(
                "Maria Oliveira",
                "maria@empresa.com.br",
                "12345678901"
        );

        when(customerRepository.existsByEmailIgnoreCase("maria@empresa.com.br")).thenReturn(true);

        assertThatThrownBy(() -> customerService.create(request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Já existe um cliente cadastrado com este e-mail.");

        verify(customerRepository, never()).save(any(Customer.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenCreatingCustomerWithDuplicateDocumentNumber() {
        CreateCustomerRequest request = new CreateCustomerRequest(
                "Maria Oliveira",
                "maria@empresa.com.br",
                "12345678901"
        );

        when(customerRepository.existsByEmailIgnoreCase("maria@empresa.com.br")).thenReturn(false);
        when(customerRepository.existsByDocumentNumber("12345678901")).thenReturn(true);

        assertThatThrownBy(() -> customerService.create(request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Já existe um cliente cadastrado com este número de documento.");

        verify(customerRepository, never()).save(any(Customer.class));
    }

    @Test
    void shouldReturnAllCustomersOrderedByName() {
        Customer first = buildCustomer(UUID.randomUUID(), "Ana Silva", "ana@empresa.com.br", "11111111111");
        Customer second = buildCustomer(UUID.randomUUID(), "Bruno Costa", "bruno@empresa.com.br", "22222222222");

        when(customerRepository.findAll(Sort.by(Sort.Direction.ASC, "name")))
                .thenReturn(List.of(first, second));

        List<CustomerResponse> responses = customerService.findAll();

        assertThat(responses).hasSize(2);
        assertThat(responses.get(0).name()).isEqualTo("Ana Silva");
        assertThat(responses.get(1).name()).isEqualTo("Bruno Costa");
    }

    @Test
    void shouldReturnCustomerWhenFoundById() {
        UUID customerId = UUID.randomUUID();
        Customer customer = buildCustomer(customerId, "Ana Silva", "ana@empresa.com.br", "11111111111");

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(customer));

        CustomerResponse response = customerService.findById(customerId);

        assertThat(response.id()).isEqualTo(customerId);
        assertThat(response.name()).isEqualTo("Ana Silva");
        assertThat(response.email()).isEqualTo("ana@empresa.com.br");
        assertThat(response.documentNumber()).isEqualTo("11111111111");
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenCustomerNotFoundById() {
        UUID customerId = UUID.randomUUID();

        when(customerRepository.findById(customerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.findById(customerId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Cliente não encontrado.");
    }

    @Test
    void shouldUpdateCustomerSuccessfullyAndNormalizeFields() {
        UUID customerId = UUID.randomUUID();
        Customer existingCustomer = buildCustomer(customerId, "Ana Silva", "ana@empresa.com.br", "11111111111");
        UpdateCustomerRequest request = new UpdateCustomerRequest(
                "  Ana Silva Souza  ",
                "  ANA.SOUZA@EMPRESA.COM.BR  ",
                "  99999999999  "
        );

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(existingCustomer));
        when(customerRepository.existsByEmailIgnoreCaseAndIdNot("ana.souza@empresa.com.br", customerId))
                .thenReturn(false);
        when(customerRepository.existsByDocumentNumberAndIdNot("99999999999", customerId))
                .thenReturn(false);
        when(customerRepository.saveAndFlush(existingCustomer)).thenReturn(existingCustomer);

        CustomerResponse response = customerService.update(customerId, request);

        assertThat(response.id()).isEqualTo(customerId);
        assertThat(response.name()).isEqualTo("Ana Silva Souza");
        assertThat(response.email()).isEqualTo("ana.souza@empresa.com.br");
        assertThat(response.documentNumber()).isEqualTo("99999999999");
        verify(customerRepository).saveAndFlush(existingCustomer);
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenUpdatingNonExistentCustomer() {
        UUID customerId = UUID.randomUUID();
        UpdateCustomerRequest request = new UpdateCustomerRequest(
                "Ana Silva",
                "ana@empresa.com.br",
                "11111111111"
        );

        when(customerRepository.findById(customerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.update(customerId, request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Cliente não encontrado.");

        verify(customerRepository, never()).saveAndFlush(any(Customer.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenUpdatingCustomerWithDuplicateEmail() {
        UUID customerId = UUID.randomUUID();
        Customer existingCustomer = buildCustomer(customerId, "Ana Silva", "ana@empresa.com.br", "11111111111");
        UpdateCustomerRequest request = new UpdateCustomerRequest(
                "Ana Silva",
                "duplicado@empresa.com.br",
                "11111111111"
        );

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(existingCustomer));
        when(customerRepository.existsByEmailIgnoreCaseAndIdNot("duplicado@empresa.com.br", customerId))
                .thenReturn(true);

        assertThatThrownBy(() -> customerService.update(customerId, request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Já existe um cliente cadastrado com este e-mail.");

        verify(customerRepository, never()).saveAndFlush(any(Customer.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenUpdatingCustomerWithDuplicateDocumentNumber() {
        UUID customerId = UUID.randomUUID();
        Customer existingCustomer = buildCustomer(customerId, "Ana Silva", "ana@empresa.com.br", "11111111111");
        UpdateCustomerRequest request = new UpdateCustomerRequest(
                "Ana Silva",
                "ana@empresa.com.br",
                "22222222222"
        );

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(existingCustomer));
        when(customerRepository.existsByEmailIgnoreCaseAndIdNot("ana@empresa.com.br", customerId))
                .thenReturn(false);
        when(customerRepository.existsByDocumentNumberAndIdNot("22222222222", customerId))
                .thenReturn(true);

        assertThatThrownBy(() -> customerService.update(customerId, request))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Já existe um cliente cadastrado com este número de documento.");

        verify(customerRepository, never()).saveAndFlush(any(Customer.class));
    }

    @Test
    void shouldDeleteCustomerSuccessfully() {
        UUID customerId = UUID.randomUUID();
        Customer existingCustomer = buildCustomer(customerId, "Ana Silva", "ana@empresa.com.br", "11111111111");

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(existingCustomer));

        customerService.delete(customerId);

        verify(customerRepository).delete(existingCustomer);
        verify(customerRepository).flush();
    }

    @Test
    void shouldThrowResourceNotFoundExceptionWhenDeletingNonExistentCustomer() {
        UUID customerId = UUID.randomUUID();

        when(customerRepository.findById(customerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.delete(customerId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Cliente não encontrado.");

        verify(customerRepository, never()).delete(any(Customer.class));
    }

    @Test
    void shouldThrowConflictExceptionWhenDeletingCustomerWithLinkedInvoices() {
        UUID customerId = UUID.randomUUID();
        Customer existingCustomer = buildCustomer(customerId, "Ana Silva", "ana@empresa.com.br", "11111111111");

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(existingCustomer));
        doThrow(new DataIntegrityViolationException("fk_invoices_customer"))
                .when(customerRepository).flush();

        assertThatThrownBy(() -> customerService.delete(customerId))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Não é possível excluir o cliente pois existem faturas vinculadas a ele.");
    }

    private Customer buildCustomer(UUID id, String name, String email, String documentNumber) {
        OffsetDateTime now = OffsetDateTime.now();
        Customer customer = new Customer();
        customer.setId(id);
        customer.setName(name);
        customer.setEmail(email);
        customer.setDocumentNumber(documentNumber);
        customer.setCreatedAt(now);
        customer.setUpdatedAt(now);
        return customer;
    }
}
