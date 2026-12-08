package com.devrenanrodrigues.smartbillingai.ai.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

import com.devrenanrodrigues.smartbillingai.ai.config.GeminiProperties;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiErrorType;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiExecutionException;
import com.devrenanrodrigues.smartbillingai.ai.exception.AiResponseValidationException;
import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class HttpGeminiClientTest {

    private static final String BASE_URL = "https://generativelanguage.googleapis.com";
    private static final String MODEL = "gemini-2.5-flash";
    private static final String EXPECTED_URL = BASE_URL + "/v1beta/models/" + MODEL + ":generateContent";
    private static final String TEST_API_KEY = "test-api-key-value";

    @Test
    void shouldSendStructuredRequestWithApiKeyHeaderAndExtractCompletionMetadata() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpGeminiClient client = new HttpGeminiClient(builder.build(), buildProperties(TEST_API_KEY));

        String geminiResponseJson = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          {
                            "text": "{\\"riskLevel\\":\\"HIGH\\",\\"recommendation\\":\\"Contato imediato\\",\\"generatedMessage\\":\\"Olá, sua fatura está vencida.\\"}"
                          }
                        ]
                      },
                      "finishReason": "STOP"
                    }
                  ],
                  "usageMetadata": {
                    "promptTokenCount": 140,
                    "candidatesTokenCount": 65,
                    "totalTokenCount": 205
                  },
                  "modelVersion": "gemini-2.5-flash"
                }
                """;

        server.expect(requestTo(EXPECTED_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", TEST_API_KEY))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.systemInstruction.parts[0].text").value("Instrução do sistema"))
                .andExpect(jsonPath("$.contents[0].role").value("user"))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value("Analise esta fatura"))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.temperature").value(0.2))
                .andExpect(jsonPath("$.generationConfig.maxOutputTokens").value(1024))
                .andExpect(jsonPath("$.generationConfig.responseSchema.type").value("OBJECT"))
                .andRespond(withSuccess(geminiResponseJson, MediaType.APPLICATION_JSON));

        GeminiPromptRequest request = new GeminiPromptRequest(
                "Instrução do sistema",
                "Analise esta fatura",
                Map.of("type", "OBJECT")
        );

        GeminiCompletionResult result = client.generateStructuredContent(request);

        server.verify();
        assertThat(result.rawContent()).contains("\"riskLevel\":\"HIGH\"");
        assertThat(result.model()).isEqualTo("gemini-2.5-flash");
        assertThat(result.promptTokens()).isEqualTo(140);
        assertThat(result.outputTokens()).isEqualTo(65);
        assertThat(result.totalTokens()).isEqualTo(205);
        assertThat(result.latencyMs()).isGreaterThanOrEqualTo(0L);
    }

    @Test
    void shouldThrowConfigurationErrorWhenApiKeyIsBlank() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpGeminiClient client = new HttpGeminiClient(builder.build(), buildProperties("   "));

        GeminiPromptRequest request = new GeminiPromptRequest("Sistema", "Prompt", null);

        assertThatThrownBy(() -> client.generateStructuredContent(request))
                .isInstanceOf(AiExecutionException.class)
                .hasMessage("A chave da API Gemini não está configurada.")
                .extracting(throwable -> ((AiExecutionException) throwable).getErrorType())
                .isEqualTo(AiErrorType.CONFIGURATION_ERROR);

        server.verify();
    }

    @Test
    void shouldThrowConfigurationErrorWhenProviderReturnsUnauthorized() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpGeminiClient client = new HttpGeminiClient(builder.build(), buildProperties(TEST_API_KEY));

        server.expect(requestTo(EXPECTED_URL))
                .andRespond(withUnauthorizedRequest());

        GeminiPromptRequest request = new GeminiPromptRequest(null, "Prompt", null);

        assertThatThrownBy(() -> client.generateStructuredContent(request))
                .isInstanceOf(AiExecutionException.class)
                .hasMessage("Falha de autenticação com a API Gemini. Verifique a configuração da chave de acesso.")
                .extracting(throwable -> ((AiExecutionException) throwable).getErrorType())
                .isEqualTo(AiErrorType.CONFIGURATION_ERROR);

        server.verify();
    }

    @Test
    void shouldThrowProviderErrorWhenProviderReturnsTooManyRequests() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpGeminiClient client = new HttpGeminiClient(builder.build(), buildProperties(TEST_API_KEY));

        server.expect(requestTo(EXPECTED_URL))
                .andRespond(withTooManyRequests());

        GeminiPromptRequest request = new GeminiPromptRequest(null, "Prompt", null);

        assertThatThrownBy(() -> client.generateStructuredContent(request))
                .isInstanceOf(AiExecutionException.class)
                .hasMessage("Limite de requisições da API Gemini excedido. Tente novamente em instantes.")
                .extracting(throwable -> ((AiExecutionException) throwable).getErrorType())
                .isEqualTo(AiErrorType.PROVIDER_ERROR);

        server.verify();
    }

    @Test
    void shouldThrowProviderErrorWhenProviderReturnsInternalServerError() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpGeminiClient client = new HttpGeminiClient(builder.build(), buildProperties(TEST_API_KEY));

        server.expect(requestTo(EXPECTED_URL))
                .andRespond(withServerError());

        GeminiPromptRequest request = new GeminiPromptRequest(null, "Prompt", null);

        assertThatThrownBy(() -> client.generateStructuredContent(request))
                .isInstanceOf(AiExecutionException.class)
                .hasMessage("O serviço de inteligência artificial retornou um erro inesperado.")
                .extracting(throwable -> ((AiExecutionException) throwable).getErrorType())
                .isEqualTo(AiErrorType.PROVIDER_ERROR);

        server.verify();
    }

    @Test
    void shouldThrowTimeoutErrorWhenRequestTimesOut() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpGeminiClient client = new HttpGeminiClient(builder.build(), buildProperties(TEST_API_KEY));

        server.expect(requestTo(EXPECTED_URL))
                .andRespond(request -> {
                    throw new HttpTimeoutException("request timed out");
                });

        GeminiPromptRequest request = new GeminiPromptRequest(null, "Prompt", null);

        assertThatThrownBy(() -> client.generateStructuredContent(request))
                .isInstanceOf(AiExecutionException.class)
                .hasMessage("Tempo limite excedido ao consultar o serviço de inteligência artificial.")
                .extracting(throwable -> ((AiExecutionException) throwable).getErrorType())
                .isEqualTo(AiErrorType.TIMEOUT);

        server.verify();
    }

    @Test
    void shouldThrowProviderErrorWhenNetworkFailureOccurs() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpGeminiClient client = new HttpGeminiClient(builder.build(), buildProperties(TEST_API_KEY));

        server.expect(requestTo(EXPECTED_URL))
                .andRespond(request -> {
                    throw new IOException("connection refused");
                });

        GeminiPromptRequest request = new GeminiPromptRequest(null, "Prompt", null);

        assertThatThrownBy(() -> client.generateStructuredContent(request))
                .isInstanceOf(AiExecutionException.class)
                .hasMessage("Não foi possível se comunicar com o serviço de inteligência artificial.")
                .extracting(throwable -> ((AiExecutionException) throwable).getErrorType())
                .isEqualTo(AiErrorType.PROVIDER_ERROR);

        server.verify();
    }

    @Test
    void shouldThrowResponseValidationExceptionWhenResponseHasNoCandidates() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpGeminiClient client = new HttpGeminiClient(builder.build(), buildProperties(TEST_API_KEY));

        server.expect(requestTo(EXPECTED_URL))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"candidates\":[]}"));

        GeminiPromptRequest request = new GeminiPromptRequest(null, "Prompt", null);

        assertThatThrownBy(() -> client.generateStructuredContent(request))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta retornada pela inteligência artificial está vazia ou incompleta.");

        server.verify();
    }

    @Test
    void shouldThrowResponseValidationExceptionWhenResponseTextIsBlank() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        HttpGeminiClient client = new HttpGeminiClient(builder.build(), buildProperties(TEST_API_KEY));

        server.expect(requestTo(EXPECTED_URL))
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"   \"}]}}]}",
                        MediaType.APPLICATION_JSON
                ));

        GeminiPromptRequest request = new GeminiPromptRequest(null, "Prompt", null);

        assertThatThrownBy(() -> client.generateStructuredContent(request))
                .isInstanceOf(AiResponseValidationException.class)
                .hasMessage("A resposta retornada pela inteligência artificial está vazia ou incompleta.");

        server.verify();
    }

    @Test
    void shouldRejectBlankUserPrompt() {
        assertThatThrownBy(() -> new GeminiPromptRequest("Sistema", "   ", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O prompt do usuário é obrigatório.");
    }

    private GeminiProperties buildProperties(String apiKey) {
        return new GeminiProperties(
                apiKey,
                BASE_URL,
                MODEL,
                Duration.ofSeconds(5),
                Duration.ofSeconds(20),
                0.2,
                1024
        );
    }
}
