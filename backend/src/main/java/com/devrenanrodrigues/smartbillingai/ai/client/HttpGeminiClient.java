package com.devrenanrodrigues.smartbillingai.ai.client;

import com.devrenanrodrigues.smartbillingai.ai.config.GeminiProperties;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class HttpGeminiClient implements GeminiClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(HttpGeminiClient.class);
    private static final int MAX_LOGGED_ERROR_BODY_LENGTH = 1000;
    private static final String API_KEY_HEADER = "x-goog-api-key";
    private static final String GENERATE_CONTENT_PATH = "/v1beta/models/{model}:generateContent";
    private static final String JSON_MIME_TYPE = "application/json";
    private static final String MISSING_API_KEY_MESSAGE = "A chave da API Gemini não está configurada.";
    private static final String AUTH_ERROR_MESSAGE = "Falha de autenticação com a API Gemini. Verifique a configuração da chave de acesso.";
    private static final String RATE_LIMIT_MESSAGE = "Limite de requisições da API Gemini excedido. Tente novamente em instantes.";
    private static final String PROVIDER_ERROR_MESSAGE = "O serviço de inteligência artificial retornou um erro inesperado.";
    private static final String TIMEOUT_MESSAGE = "Tempo limite excedido ao consultar o serviço de inteligência artificial.";
    private static final String COMMUNICATION_ERROR_MESSAGE = "Não foi possível se comunicar com o serviço de inteligência artificial.";
    private static final String EMPTY_RESPONSE_MESSAGE = "A resposta retornada pela inteligência artificial está vazia ou incompleta.";

    private final RestClient geminiRestClient;
    private final GeminiProperties geminiProperties;

    public HttpGeminiClient(
            @Qualifier("geminiRestClient") RestClient geminiRestClient,
            GeminiProperties geminiProperties
    ) {
        this.geminiRestClient = geminiRestClient;
        this.geminiProperties = geminiProperties;
    }

    @Override
    public GeminiCompletionResult generateStructuredContent(GeminiPromptRequest request) {
        String apiKey = requireConfiguredApiKey();
        GeminiApiRequest apiRequest = buildApiRequest(request);

        long startNanos = System.nanoTime();
        GeminiApiResponse apiResponse = executeRequest(apiKey, apiRequest);
        long latencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        if (apiResponse == null) {
            logEmptyResponse(null);
            throw new AiResponseValidationException(EMPTY_RESPONSE_MESSAGE);
        }

        String rawContent = apiResponse.extractText();
        if (rawContent.isBlank()) {
            logEmptyResponse(apiResponse);
            throw new AiResponseValidationException(EMPTY_RESPONSE_MESSAGE);
        }

        String resolvedModel = apiResponse.modelVersion() != null && !apiResponse.modelVersion().isBlank()
                ? apiResponse.modelVersion()
                : geminiProperties.model();

        return new GeminiCompletionResult(
                rawContent,
                resolvedModel,
                apiResponse.promptTokens(),
                apiResponse.outputTokens(),
                apiResponse.totalTokens(),
                latencyMs
        );
    }

    private String requireConfiguredApiKey() {
        String apiKey = geminiProperties.apiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new AiExecutionException(AiErrorType.CONFIGURATION_ERROR, MISSING_API_KEY_MESSAGE);
        }
        return apiKey.trim();
    }

    private GeminiApiRequest buildApiRequest(GeminiPromptRequest request) {
        GeminiApiRequest.Content systemInstruction = request.systemInstruction() != null
                && !request.systemInstruction().isBlank()
                ? new GeminiApiRequest.Content(null, List.of(new GeminiApiRequest.Part(request.systemInstruction())))
                : null;

        List<GeminiApiRequest.Content> contents = List.of(
                new GeminiApiRequest.Content("user", List.of(new GeminiApiRequest.Part(request.userPrompt())))
        );

        GeminiApiRequest.GenerationConfig generationConfig = new GeminiApiRequest.GenerationConfig(
                geminiProperties.temperature(),
                geminiProperties.maxOutputTokens(),
                JSON_MIME_TYPE,
                request.responseSchema()
        );

        return new GeminiApiRequest(systemInstruction, contents, generationConfig);
    }

    private GeminiApiResponse executeRequest(String apiKey, GeminiApiRequest apiRequest) {
        try {
            return geminiRestClient.post()
                    .uri(GENERATE_CONTENT_PATH, geminiProperties.model())
                    .header(API_KEY_HEADER, apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(apiRequest)
                    .retrieve()
                    .body(GeminiApiResponse.class);
        } catch (RestClientResponseException exception) {
            logHttpError(exception);
            throw mapHttpStatusException(exception);
        } catch (ResourceAccessException exception) {
            logTransportError(exception);
            if (isTimeoutCause(exception)) {
                throw new AiExecutionException(AiErrorType.TIMEOUT, TIMEOUT_MESSAGE, exception);
            }
            throw new AiExecutionException(AiErrorType.PROVIDER_ERROR, COMMUNICATION_ERROR_MESSAGE, exception);
        } catch (RestClientException exception) {
            logTransportError(exception);
            throw new AiExecutionException(AiErrorType.PROVIDER_ERROR, PROVIDER_ERROR_MESSAGE, exception);
        }
    }

    private void logEmptyResponse(GeminiApiResponse apiResponse) {
        if (apiResponse == null) {
            LOGGER.warn(
                    "gemini_empty_response model={} candidatesCount=0 finishReason=null promptTokens=0 outputTokens=0 totalTokens=0",
                    geminiProperties.model()
            );
            return;
        }

        int candidatesCount = apiResponse.candidates() != null ? apiResponse.candidates().size() : 0;
        String finishReason = candidatesCount > 0 && apiResponse.candidates().get(0) != null
                ? apiResponse.candidates().get(0).finishReason()
                : null;
        String resolvedModel = apiResponse.modelVersion() != null && !apiResponse.modelVersion().isBlank()
                ? apiResponse.modelVersion()
                : geminiProperties.model();

        LOGGER.warn(
                "gemini_empty_response model={} candidatesCount={} finishReason={} promptTokens={} outputTokens={} totalTokens={}",
                resolvedModel,
                candidatesCount,
                finishReason,
                apiResponse.promptTokens(),
                apiResponse.outputTokens(),
                apiResponse.totalTokens()
        );
    }

    private void logHttpError(RestClientResponseException exception) {
        String responseBody = exception.getResponseBodyAsString();
        String truncatedBody = responseBody != null && responseBody.length() > MAX_LOGGED_ERROR_BODY_LENGTH
                ? responseBody.substring(0, MAX_LOGGED_ERROR_BODY_LENGTH)
                : responseBody;
        LOGGER.warn(
                "gemini_http_error model={} statusCode={} responseBody={}",
                geminiProperties.model(),
                exception.getStatusCode().value(),
                truncatedBody
        );
    }

    private void logTransportError(RestClientException exception) {
        Throwable rootCause = resolveRootCause(exception);
        LOGGER.warn(
                "gemini_client_error model={} exceptionClass={} rootCauseClass={} rootCauseMessage={}",
                geminiProperties.model(),
                exception.getClass().getName(),
                rootCause.getClass().getName(),
                rootCause.getMessage()
        );
    }

    private Throwable resolveRootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private AiExecutionException mapHttpStatusException(RestClientResponseException exception) {
        int statusCode = exception.getStatusCode().value();
        if (statusCode == 401 || statusCode == 403) {
            return new AiExecutionException(AiErrorType.CONFIGURATION_ERROR, AUTH_ERROR_MESSAGE, exception);
        }
        if (statusCode == 429) {
            return new AiExecutionException(AiErrorType.PROVIDER_ERROR, RATE_LIMIT_MESSAGE, exception);
        }
        return new AiExecutionException(AiErrorType.PROVIDER_ERROR, PROVIDER_ERROR_MESSAGE, exception);
    }

    private boolean isTimeoutCause(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof HttpTimeoutException || current instanceof SocketTimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
