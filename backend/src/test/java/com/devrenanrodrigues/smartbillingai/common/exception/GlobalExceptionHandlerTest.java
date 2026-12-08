package com.devrenanrodrigues.smartbillingai.common.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import com.devrenanrodrigues.smartbillingai.support.security.UnauthorizedSupportAccessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;
    private HttpServletRequest request;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
        request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/customers");
    }

    @Test
    void shouldHandleResourceNotFoundException() {
        ResponseEntity<ApiErrorResponse> response = handler.handleResourceNotFound(
                new ResourceNotFoundException("Cliente não encontrado."),
                request
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(404);
        assertThat(response.getBody().message()).isEqualTo("Cliente não encontrado.");
        assertThat(response.getBody().path()).isEqualTo("/api/customers");
        assertThat(response.getBody().fieldErrors()).isEmpty();
    }

    @Test
    void shouldHandleConflictException() {
        ResponseEntity<ApiErrorResponse> response = handler.handleConflict(
                new ConflictException("Conflito de dados."),
                request
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(409);
        assertThat(response.getBody().message()).isEqualTo("Conflito de dados.");
    }

    @Test
    void shouldHandleConstraintViolationException() {
        @SuppressWarnings("unchecked")
        ConstraintViolation<Object> violation = mock(ConstraintViolation.class);
        Path propertyPath = mock(Path.class);
        when(propertyPath.toString()).thenReturn("email");
        when(violation.getPropertyPath()).thenReturn(propertyPath);
        when(violation.getMessage()).thenReturn("Informe um endereço de e-mail válido.");

        ResponseEntity<ApiErrorResponse> response = handler.handleConstraintViolation(
                new ConstraintViolationException(Set.of(violation)),
                request
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().message()).isEqualTo("Dados inválidos na requisição.");
        assertThat(response.getBody().fieldErrors())
                .containsExactly(new FieldValidationError("email", "Informe um endereço de e-mail válido."));
    }

    @Test
    void shouldHandleTypeMismatchExceptionForUuidAndNonUuidTypes() {
        MethodArgumentTypeMismatchException uuidMismatch = new MethodArgumentTypeMismatchException(
                "abc",
                UUID.class,
                "id",
                null,
                new IllegalArgumentException("Invalid UUID")
        );
        MethodArgumentTypeMismatchException integerMismatch = new MethodArgumentTypeMismatchException(
                "abc",
                Integer.class,
                "page",
                null,
                new NumberFormatException("Invalid integer")
        );

        ResponseEntity<ApiErrorResponse> uuidResponse = handler.handleTypeMismatch(uuidMismatch, request);
        ResponseEntity<ApiErrorResponse> integerResponse = handler.handleTypeMismatch(integerMismatch, request);

        assertThat(uuidResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(uuidResponse.getBody()).isNotNull();
        assertThat(uuidResponse.getBody().message()).isEqualTo("O parâmetro 'id' deve ser um UUID válido.");

        assertThat(integerResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(integerResponse.getBody()).isNotNull();
        assertThat(integerResponse.getBody().message()).isEqualTo("Valor inválido para o parâmetro 'page'.");
    }

    @Test
    void shouldResolveSpecificMessagesForDataIntegrityViolations() {
        ResponseEntity<ApiErrorResponse> emailResponse = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("error", new RuntimeException("uq_customers_email")),
                request
        );
        ResponseEntity<ApiErrorResponse> documentResponse = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("error", new RuntimeException("uq_customers_document_number")),
                request
        );
        ResponseEntity<ApiErrorResponse> invoiceResponse = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("error", new RuntimeException("fk_invoices_customer")),
                request
        );
        ResponseEntity<ApiErrorResponse> genericResponse = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("error", new RuntimeException("other_constraint")),
                request
        );

        assertThat(emailResponse.getBody()).isNotNull();
        assertThat(emailResponse.getBody().message())
                .isEqualTo("Já existe um cliente cadastrado com este e-mail.");
        assertThat(documentResponse.getBody()).isNotNull();
        assertThat(documentResponse.getBody().message())
                .isEqualTo("Já existe um cliente cadastrado com este número de documento.");
        assertThat(invoiceResponse.getBody()).isNotNull();
        assertThat(invoiceResponse.getBody().message())
                .isEqualTo("Não é possível excluir o cliente pois existem faturas vinculadas a ele.");
        assertThat(genericResponse.getBody()).isNotNull();
        assertThat(genericResponse.getBody().message())
                .isEqualTo("Operação não permitida devido a conflito de integridade de dados.");
    }

    @Test
    void shouldHandleAiExecutionExceptionByErrorType() {
        ResponseEntity<ApiErrorResponse> timeoutResponse = handler.handleAiExecution(
                new AiExecutionException(AiErrorType.TIMEOUT, "Tempo limite excedido."),
                request
        );
        ResponseEntity<ApiErrorResponse> configResponse = handler.handleAiExecution(
                new AiExecutionException(AiErrorType.CONFIGURATION_ERROR, "Chave não configurada."),
                request
        );
        ResponseEntity<ApiErrorResponse> providerResponse = handler.handleAiExecution(
                new AiExecutionException(AiErrorType.PROVIDER_ERROR, "Erro no provedor."),
                request
        );

        assertThat(timeoutResponse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(timeoutResponse.getBody()).isNotNull();
        assertThat(timeoutResponse.getBody().status()).isEqualTo(503);
        assertThat(timeoutResponse.getBody().message()).isEqualTo("Tempo limite excedido.");

        assertThat(configResponse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(configResponse.getBody()).isNotNull();
        assertThat(configResponse.getBody().status()).isEqualTo(503);

        assertThat(providerResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(providerResponse.getBody()).isNotNull();
        assertThat(providerResponse.getBody().status()).isEqualTo(502);
        assertThat(providerResponse.getBody().message()).isEqualTo("Erro no provedor.");
    }

    @Test
    void shouldHandleAiResponseValidationExceptionAsBadGateway() {
        ResponseEntity<ApiErrorResponse> response = handler.handleAiResponseValidation(
                new AiResponseValidationException("Resposta inválida da IA."),
                request
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(502);
        assertThat(response.getBody().message()).isEqualTo("Resposta inválida da IA.");
    }

    @Test
    void shouldHandleUnauthorizedSupportAccessExceptionAsUnauthorized() {
        ResponseEntity<ApiErrorResponse> response = handler.handleUnauthorizedSupportAccess(
                new UnauthorizedSupportAccessException("Token de sessão de suporte ausente, inválido ou expirado."),
                request
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(401);
        assertThat(response.getBody().message())
                .isEqualTo("Token de sessão de suporte ausente, inválido ou expirado.");
        assertThat(response.getBody().fieldErrors()).isEmpty();
    }

    @Test
    void shouldHandleUnexpectedException() {
        ResponseEntity<ApiErrorResponse> response = handler.handleUnexpectedException(
                new IllegalStateException("Falha inesperada"),
                request
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(500);
        assertThat(response.getBody().message()).isEqualTo("Ocorreu um erro interno inesperado.");
    }
}
