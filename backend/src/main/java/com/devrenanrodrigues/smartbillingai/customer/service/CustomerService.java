package com.devrenanrodrigues.smartbillingai.customer.service;

import com.devrenanrodrigues.smartbillingai.common.exception.ConflictException;
import com.devrenanrodrigues.smartbillingai.common.exception.ResourceNotFoundException;
import com.devrenanrodrigues.smartbillingai.customer.dto.CreateCustomerRequest;
import com.devrenanrodrigues.smartbillingai.customer.dto.CustomerResponse;
import com.devrenanrodrigues.smartbillingai.customer.dto.UpdateCustomerRequest;
import com.devrenanrodrigues.smartbillingai.customer.entity.Customer;
import com.devrenanrodrigues.smartbillingai.customer.repository.CustomerRepository;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerService {

    private static final String CUSTOMER_NOT_FOUND_MESSAGE = "Cliente não encontrado.";
    private static final String DUPLICATE_EMAIL_MESSAGE = "Já existe um cliente cadastrado com este e-mail.";
    private static final String DUPLICATE_DOCUMENT_MESSAGE = "Já existe um cliente cadastrado com este número de documento.";
    private static final String CUSTOMER_LINKED_TO_INVOICES_MESSAGE = "Não é possível excluir o cliente pois existem faturas vinculadas a ele.";

    private final CustomerRepository customerRepository;

    public CustomerService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    @Transactional
    public CustomerResponse create(CreateCustomerRequest request) {
        String normalizedName = request.name().trim();
        String normalizedEmail = normalizeEmail(request.email());
        String normalizedDocument = request.documentNumber().trim();

        validateUniquenessForCreation(normalizedEmail, normalizedDocument);

        Customer customer = new Customer();
        customer.setName(normalizedName);
        customer.setEmail(normalizedEmail);
        customer.setDocumentNumber(normalizedDocument);

        Customer savedCustomer = customerRepository.save(customer);
        return CustomerResponse.fromEntity(savedCustomer);
    }

    @Transactional(readOnly = true)
    public List<CustomerResponse> findAll() {
        return customerRepository.findAll(Sort.by(Sort.Direction.ASC, "name"))
                .stream()
                .map(CustomerResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public CustomerResponse findById(UUID id) {
        Customer customer = getExistingCustomer(id);
        return CustomerResponse.fromEntity(customer);
    }

    @Transactional
    public CustomerResponse update(UUID id, UpdateCustomerRequest request) {
        Customer customer = getExistingCustomer(id);

        String normalizedName = request.name().trim();
        String normalizedEmail = normalizeEmail(request.email());
        String normalizedDocument = request.documentNumber().trim();

        validateUniquenessForUpdate(id, normalizedEmail, normalizedDocument);

        customer.setName(normalizedName);
        customer.setEmail(normalizedEmail);
        customer.setDocumentNumber(normalizedDocument);

        Customer updatedCustomer = customerRepository.saveAndFlush(customer);
        return CustomerResponse.fromEntity(updatedCustomer);
    }

    @Transactional
    public void delete(UUID id) {
        Customer customer = getExistingCustomer(id);
        try {
            customerRepository.delete(customer);
            customerRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException(CUSTOMER_LINKED_TO_INVOICES_MESSAGE);
        }
    }

    private Customer getExistingCustomer(UUID id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(CUSTOMER_NOT_FOUND_MESSAGE));
    }

    private void validateUniquenessForCreation(String email, String documentNumber) {
        if (customerRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException(DUPLICATE_EMAIL_MESSAGE);
        }
        if (customerRepository.existsByDocumentNumber(documentNumber)) {
            throw new ConflictException(DUPLICATE_DOCUMENT_MESSAGE);
        }
    }

    private void validateUniquenessForUpdate(UUID id, String email, String documentNumber) {
        if (customerRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw new ConflictException(DUPLICATE_EMAIL_MESSAGE);
        }
        if (customerRepository.existsByDocumentNumberAndIdNot(documentNumber, id)) {
            throw new ConflictException(DUPLICATE_DOCUMENT_MESSAGE);
        }
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
