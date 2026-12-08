# Smart Billing AI

Plataforma inteligente de gestão de cobranças recorrentes, pagamentos e recuperação de inadimplência, utilizando Inteligência Artificial para automatizar processos e gerar insights financeiros.

## Contexto do Projeto

Este repositório é um **protótipo de estudo independente**, desenvolvido como preparação técnica para o processo seletivo de **Estágio em Desenvolvimento com IA (AI Engineer) na Bemobi**.

A arquitetura foi inspirada nos desafios reais do modelo de negócios **B2B2C** de pagamentos recorrentes para serviços essenciais, explorando o uso de **agentes de IA (Gemini API)**, **orquestração determinística com regras de negócio**, **observabilidade** e **testes automatizados**.

> *Nota: Projeto exclusivamente educacional e sem vínculo oficial com a Bemobi.*

---

## 1. Problema Resolvido

Operações financeiras e de cobrança recorrente lidam diariamente com três desafios principais:

1. **Inadimplência e comunicação de cobrança**: identificar faturas vencidas, avaliar o risco com base no histórico de tentativas de pagamento e redigir abordagens adequadas sem prometer condições comerciais não autorizadas.
2. **Análise operacional e conciliação**: acompanhar taxas de aprovação e recusa por método de pagamento e detectar divergências entre o status das faturas e os pagamentos efetivamente aprovados.
3. **Atendimento financeiro ao cliente**: responder dúvidas sobre faturas, vencimentos, tentativas de pagamento e saldo devedor sem expor identificadores internos (`UUID`) ou dados de outros clientes.

O **Smart Billing AI** resolve esses problemas separando responsabilidades: **o backend Java executa todas as regras financeiras e consultas ao banco de dados**, enquanto **a API Gemini atua exclusivamente na interpretação e geração de análises e respostas estruturadas**, validadas antes de serem retornadas ou persistidas.

---

## 2. Principais Funcionalidades

### Gestão Financeira (Core)
- **Clientes (`customers`)**: cadastro, listagem, consulta por ID, atualização e exclusão (bloqueada quando há faturas vinculadas).
- **Faturas (`invoices`)**: emissão com status inicial `PENDING`, consulta geral e por cliente, atualização (enquanto em aberto), cancelamento (`CANCELLED`) e controle de vencimento.
- **Pagamentos (`payments`)**: registro de tentativas (`PENDING`) e **simulação de processamento (`APPROVED` ou `DECLINED`)**, atualizando automaticamente a fatura para `PAID` somente quando a soma dos pagamentos aprovados atinge o valor total da fatura.

> **Importante:** Os pagamentos atuais são registrados e simulados localmente para fins de fluxo financeiro e testes, sem integração real com gateways ou adquirentes.

### Agentes de Inteligência Artificial
- **Recovery Agent**: análise de risco e recomendação de cobrança para faturas vencidas.
- **Payment Intelligence Agent**: diagnóstico operacional e tendências de aprovação e recusa em um período.
- **Customer Support Agent**: atendimento informativo autenticado para clientes sobre faturas, vencimentos, pagamentos e débitos em aberto.
- **Reconciliation Agent**: auditoria determinística de divergências entre faturas e pagamentos com resumo explicativo por IA.

---

## 3. Arquitetura

A aplicação segue uma arquitetura em camadas (`Controller` -> `Service` -> `Repository` -> `Entity`), com um núcleo dedicado (`ai/`) para orquestração, cliente HTTP do Gemini, ferramentas de contexto controladas e observabilidade.

---

## 4. Tecnologias Utilizadas

| Tecnologia | Uso no Projeto |
|---|---|
| **Java 21** | Linguagem principal do backend |
| **Spring Boot 4.2.0** | Framework web, DI, validação e configuração |
| **Spring Web MVC** | Exposição dos endpoints REST |
| **Spring Data JPA** | Persistência, projeções e consultas |
| **PostgreSQL 16** | Banco de dados relacional principal |
| **Flyway** | Migrações versionadas (`V1`, `V2`, `V3`) |
| **Spring Boot Actuator** | Métricas e observabilidade via `MeterRegistry` |
| **Gemini API (`v1beta`)** | Geração de conteúdo estruturado em JSON |
| **JUnit 5 & Mockito** | Testes unitários e de integração |
| **Maven (`mvnw`)** | Build e gerenciamento de dependências |
| **Docker Compose** | Containerização do PostgreSQL |

---

## 5. Agentes de Inteligência Artificial

### 5.1. Recovery Agent
- **Objetivo**: avaliar faturas elegíveis para recuperação (vencidas e com saldo em aberto) e gerar recomendação estratégica e mensagem de cobrança em português brasileiro.
- **Entrada controlada**: `BillingContextTool` fornece `OverdueInvoiceContext` (dados da fatura, valor pago, saldo restante, dias de atraso, tentativas recentes e histórico agregado do cliente).
- **Saída validada (`RecoveryAiOutput`)**: `riskLevel` (`LOW`, `MEDIUM`, `HIGH`), `recommendation` e `generatedMessage`, persistidos em `recovery_recommendations`.

### 5.2. Payment Intelligence Agent
- **Objetivo**: interpretar indicadores agregados de transações em um período (padrão de 30 dias quando não informado, máximo de 365 dias) e opcionalmente filtrados por método de pagamento.
- **Entrada controlada**: `PaymentAnalyticsTool` e `PaymentMetricsCalculator` produzem `PaymentAnalyticsContext` (taxas de aprovação, recusa e reembolso, volume aprovado, métricas por método, tendência temporal e comparação com o período anterior).
- **Saída validada (`PaymentIntelligenceAiOutput`)**: `healthStatus` (`HEALTHY`, `ATTENTION`, `CRITICAL`), `executiveSummary`, `keyFindings`, `detectedRisks` e `recommendations`, persistidos em `payment_intelligence_reports` com snapshot JSONB.

### 5.3. Customer Support Agent
- **Objetivo**: responder dúvidas de clientes autenticados sobre faturas, vencimentos, pagamentos e débitos em aberto.
- **Entrada controlada**: `CustomerSupportContextTool` consulta apenas os dados do cliente autenticado e utiliza `InvoicePublicCodeGenerator` (SHA-256 + Base32 determinístico de tamanho fixo, prefixo `INV-`) para ocultar `UUID`s internos e dados pessoais (PII).
- **Saída validada (`CustomerSupportAiOutput`)**: `topic` (`INVOICES`, `DUE_DATES`, `PAYMENTS`, `OPEN_DEBTS`, `OUT_OF_SCOPE`), `answer` e `referencedInvoiceCodes` (validados estritamente contra os códigos presentes no contexto do cliente). Não há persistência de histórico de conversas.

### 5.4. Reconciliation Agent
- **Objetivo**: auditar a consistência financeira entre todas as faturas e seus pagamentos vinculados.
- **Regras determinísticas no backend**: `ReconciliationContextTool` identifica divergências antes de acionar a IA:
  - `PAID_WITHOUT_SUFFICIENT_APPROVED_PAYMENTS`: fatura `PAID` cujo valor aprovado é menor que o valor da fatura.
  - `OVERPAID_INVOICE`: soma de pagamentos `APPROVED` maior que o valor da fatura.
  - `CANCELLED_WITH_APPROVED_PAYMENTS`: fatura `CANCELLED` com pagamentos `APPROVED`.
  - `OPEN_INVOICE_FULLY_PAID`: fatura `PENDING` ou `OVERDUE` com pagamentos `APPROVED` suficientes para quitação.
- **Saída validada (`ReconciliationAiOutput`)**: `overallStatus` (`RECONCILED`, `ATTENTION`, `CRITICAL`), `executiveSummary`, `keyFindings` e `recommendedActions`, persistidos em `reconciliation_reports`. O Gemini apenas analisa e explica as divergências detectadas pelo backend.

---

## 6. AI Orchestrator

O `AiOrchestrator` centraliza a execução dos quatro agentes (`AiAgentType`: `RECOVERY_AGENT`, `PAYMENT_INTELLIGENCE_AGENT`, `CUSTOMER_SUPPORT_AGENT`, `RECONCILIATION_AGENT`):

- Mede latência, registra tokens (`promptTokens`, `outputTokens`, `totalTokens`), modelo e status (`SUCCESS`, `TIMEOUT`, `CONFIGURATION_ERROR`, `VALIDATION_ERROR`, `PROVIDER_ERROR`) por meio do `StructuredAiExecutionTracker` (logs estruturados e métricas `ai.executions.total`, `ai.executions.latency`, `ai.tokens.total`).
- Falhas HTTP, timeouts e respostas vazias são convertidos em `AiExecutionException` ou `AiResponseValidationException`, mapeados pelo `GlobalExceptionHandler` para `503 Service Unavailable` ou `502 Bad Gateway`.

---

## 7. Integração com Gemini

O `HttpGeminiClient` envia requisições HTTP via `RestClient` para `${ai.gemini.base-url}/v1beta/models/{model}:generateContent` com:
- Header `x-goog-api-key`.
- `generationConfig.responseMimeType = "application/json"`.
- `responseSchema` específico por agente, `temperature` e `maxOutputTokens` configuráveis.

---

## 8. Fluxo de Execução dos Agentes

```text
Controller -> Service -> ContextTool (leitura controlada no PostgreSQL)
                              |
                              v
                        AiOrchestrator -> Agent -> PromptBuilder -> HttpGeminiClient (Gemini API)
                                                                          |
                                                                          v
Service <- PersistenceService (opcional) <- AiAgentOutput <- ResponseValidator (JSON estrito + regras)
```

1. **Context Tools** (`BillingContextTool`, `PaymentAnalyticsTool`, `CustomerSupportContextTool`, `ReconciliationContextTool`): executam consultas somente leitura (`@Transactional(readOnly = true)`) e aplicam cálculos determinísticos. Os agentes **não** possuem dependência direta de repositórios.
2. **Prompt Builders**: serializam o contexto em delimitadores XML (`<context_data>`, `<analytics_context>`, `<reconciliation_context>`, `<customer_question>`), aplicam instruções de proteção contra prompt injection e definem o `responseSchema`.
3. **Response Validators**: validam JSON estrito (sem markdown, texto adicional ou campos extras), enums, limites de tamanho e, no caso do suporte, garantem ausência de `UUID`s e alucinações de códigos `INV-...`.

---

## 9. Estrutura de Diretórios

```text
smart-billing-ai/
├── backend/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/devrenanrodrigues/smartbillingai/
│   │   │   │   ├── ai/
│   │   │   │   │   ├── client/          # GeminiClient, HttpGeminiClient, DTOs HTTP
│   │   │   │   │   ├── config/          # GeminiProperties, GeminiClientConfig
│   │   │   │   │   ├── exception/       # AiExecutionException, AiResponseValidationException
│   │   │   │   │   ├── observability/   # AiExecutionTracker, métricas e logs
│   │   │   │   │   ├── orchestrator/    # AiOrchestrator, AiAgentType
│   │   │   │   │   └── tool/            # Context Tools e calculadora de métricas
│   │   │   │   ├── common/exception/    # GlobalExceptionHandler, ApiErrorResponse
│   │   │   │   ├── customer/            # CRUD de clientes
│   │   │   │   ├── invoice/             # CRUD, cancelamento e projeções de faturas
│   │   │   │   ├── payment/             # Registro, simulação e agregados de pagamentos
│   │   │   │   ├── recovery/            # Recovery Agent, serviço, entidade e REST
│   │   │   │   ├── intelligence/        # Payment Intelligence Agent, relatório e REST
│   │   │   │   ├── support/             # Customer Support Agent, segurança HMAC e REST
│   │   │   │   └── reconciliation/      # Reconciliation Agent, relatório e REST
│   │   │   └── resources/
│   │   │       ├── db/migration/        # V1, V2, V3 (Flyway)
│   │   │       └── application.yml
│   │   └── test/                        # Testes unitários e de integração
│   └── pom.xml
├── frontend/                            # Diretório reservado (sem implementação atual)
├── postman/
│   └── Smart Billing AI.postman_collection.json
├── .env.example
├── docker-compose.yml
└── README.md
```

---

## 10. Modelo de Dados

As tabelas são gerenciadas via Flyway com `spring.jpa.hibernate.ddl-auto=validate`:

- **`customers`** (`V1`): `id` (UUID), `name`, `email` (único), `document_number` (único), `created_at`, `updated_at`.
- **`invoices`** (`V1`): `id` (UUID), `customer_id` (FK), `amount`, `due_date`, `status` (`PENDING`, `PAID`, `OVERDUE`, `CANCELLED`), `description`, `created_at`, `updated_at`.
- **`payments`** (`V1`): `id` (UUID), `invoice_id` (FK), `amount`, `payment_method`, `status` (`PENDING`, `APPROVED`, `DECLINED`, `REFUNDED`), `transaction_date`, `created_at`.
- **`recovery_recommendations`** (`V1`): `id` (UUID), `invoice_id` (FK), `risk_level` (`LOW`, `MEDIUM`, `HIGH`), `recommendation`, `generated_message`, `created_at`.
- **`payment_intelligence_reports`** (`V2`): métricas consolidadas do período, `health_status`, `executive_summary`, `key_findings` (JSONB), `detected_risks` (JSONB), `recommendations` (JSONB), `metrics_snapshot` (JSONB), `created_at`.
- **`reconciliation_reports`** (`V3`): contadores globais de conciliação, `overall_status`, `executive_summary`, `key_findings` (JSONB), `recommended_actions` (JSONB), `reconciliation_snapshot` (JSONB), `created_at`.

---

## 11. Endpoints REST

### Customers (`/api/customers`)
| Método | Endpoint | Descrição |
|---|---|---|
| `POST` | `/api/customers` | Cadastra um cliente (`201 Created`) |
| `GET` | `/api/customers` | Lista clientes ordenados por nome |
| `GET` | `/api/customers/{id}` | Consulta cliente por UUID |
| `PUT` | `/api/customers/{id}` | Atualiza cliente existente |
| `DELETE` | `/api/customers/{id}` | Remove cliente sem faturas vinculadas (`204 No Content`) |

### Invoices (`/api/invoices`)
| Método | Endpoint | Descrição |
|---|---|---|
| `POST` | `/api/invoices` | Emite nova fatura (`201 Created`) |
| `GET` | `/api/invoices` | Lista todas as faturas |
| `GET` | `/api/invoices/{id}` | Consulta fatura por UUID |
| `GET` | `/api/invoices/customer/{customerId}` | Lista faturas de um cliente |
| `PUT` | `/api/invoices/{id}` | Atualiza fatura em aberto |
| `PATCH` | `/api/invoices/{id}/cancel` | Cancela fatura (`CANCELLED`) |

### Payments (`/api/payments`)
| Método | Endpoint | Descrição |
|---|---|---|
| `POST` | `/api/payments` | Registra tentativa de pagamento (`PENDING`) |
| `GET` | `/api/payments` | Lista todos os pagamentos |
| `GET` | `/api/payments/{id}` | Consulta pagamento por UUID |
| `GET` | `/api/payments/invoice/{invoiceId}` | Lista pagamentos de uma fatura |
| `POST` | `/api/payments/{id}/simulate` | Simula aprovação (`APPROVED`) ou recusa (`DECLINED`) |

### Recovery (`/api/recovery`)
| Método | Endpoint | Descrição |
|---|---|---|
| `POST` | `/api/recovery/invoices/{invoiceId}/analyze` | Analisa fatura vencida e salva recomendação (`201 Created`) |
| `GET` | `/api/recovery/recommendations` | Lista recomendações geradas |
| `GET` | `/api/recovery/recommendations/{id}` | Consulta recomendação por UUID |
| `GET` | `/api/recovery/invoices/{invoiceId}/recommendations` | Lista recomendações de uma fatura |

### Payment Intelligence (`/api/payment-intelligence`)
| Método | Endpoint | Descrição |
|---|---|---|
| `POST` | `/api/payment-intelligence/analyze` | Gera e persiste relatório analítico de pagamentos (`201 Created`) |
| `GET` | `/api/payment-intelligence/reports` | Lista relatórios de inteligência |
| `GET` | `/api/payment-intelligence/reports/{id}` | Consulta relatório por UUID |

### Customer Support (`/api/support`)
| Método | Endpoint | Autenticação | Descrição |
|---|---|---|---|
| `POST` | `/api/support/sessions` | `X-Internal-Api-Key` | Emite token HMAC de sessão para um `customerId` (`201 Created`) |
| `POST` | `/api/support/questions` | `Authorization: Bearer <token>` | Envia pergunta do cliente autenticado ao agente (`200 OK`) |

### Reconciliation (`/api/reconciliation`)
| Método | Endpoint | Descrição |
|---|---|---|
| `POST` | `/api/reconciliation/run` | Executa conciliação determinística e análise por IA (`201 Created`) |
| `GET` | `/api/reconciliation/reports` | Lista relatórios de conciliação |
| `GET` | `/api/reconciliation/reports/{id}` | Consulta relatório de conciliação por UUID |

---

## 12. Autenticação e Segurança

- **Usuários internos / endpoints administrativos**: ainda **não existe autenticação completa** (login, RBAC ou Spring Security com usuários/papéis) para os módulos de clientes, faturas, pagamentos, recuperação, inteligência e conciliação.
- **Mecanismo de sessão do Customer Support**:
  1. Um serviço interno autenticado envia `X-Internal-Api-Key` para `POST /api/support/sessions` informando o `customerId`. A chave é validada com comparação em tempo constante (`MessageDigest.isEqual` sobre SHA-256) via `InternalOperatorAuthenticator`.
  2. O backend (`HmacSupportSessionTokenService`) gera um token assinado com **HMAC-SHA256** contendo `sub` (`customerId`), `iat`, `exp`, `iss` e `purpose = CUSTOMER_SUPPORT_SESSION`, com TTL curto (`15m` por padrão, máximo `60m`) e segredo mínimo de 32 bytes (`SUPPORT_SESSION_SECRET`).
  3. O cliente utiliza `Authorization: Bearer <token>` em `POST /api/support/questions`, resolvido por `BearerTokenCustomerIdentityResolver`, que também confirma se o cliente ainda existe no banco.
  4. **Limitações**: não há revogação/blacklist de tokens emitidos antes da expiração, nem provedor de identidade externo (OAuth2/OIDC); além disso, não existe isolamento multi-tenant completo na plataforma (o isolamento estrito por cliente autenticado aplica-se ao fluxo de `CustomerSupportContextTool` e `/api/support/questions`).

---

## 13. Pré-requisitos

- **Java 21** (JDK 21+)
- **Docker** e **Docker Compose** (ou PostgreSQL 16 local)
- **Chave de API do Google Gemini** (necessária para executar os agentes de IA)

---

## 14. Variáveis de Ambiente

Copie `.env.example` para `.env` na raiz do repositório e preencha todos os valores locais (nunca versione `.env`):

| Variável | Descrição | Exemplo / Referência |
|---|---|---|
| `POSTGRES_HOST` | Host do PostgreSQL | `localhost` |
| `POSTGRES_PORT` | Porta do PostgreSQL | `5432` |
| `POSTGRES_DB` | Nome do banco de dados | `smart_billing_ai` |
| `POSTGRES_USER` | Usuário do banco | `admin` |
| `POSTGRES_PASSWORD` | Senha do banco | *(definir localmente)* |
| `GEMINI_API_KEY` | Chave da API Gemini | *(definir localmente)* |
| `GEMINI_MODEL` | Modelo Gemini utilizado | `gemini-3.5-flash-lite` |
| `GEMINI_BASE_URL` | URL base da API Gemini | `https://generativelanguage.googleapis.com` |
| `GEMINI_CONNECT_TIMEOUT_MS` | Timeout de conexão HTTP (ms) | `5000` |
| `GEMINI_READ_TIMEOUT_MS` | Timeout de leitura HTTP (ms) | `20000` |
| `SUPPORT_SESSION_SECRET` | Segredo HMAC (>= 32 caracteres) | *(definir localmente)* |
| `SUPPORT_SESSION_TTL_MINUTES` | Validade do token de suporte (min) | `15` |
| `SUPPORT_SESSION_MAX_TTL_MINUTES` | Validade máxima aceita na verificação | `60` |
| `SUPPORT_SESSION_ISSUER` | Emissor (`iss`) esperado nos tokens | `smart-billing-ai` |
| `INTERNAL_OPERATOR_API_KEY` | Chave compartilhada para emitir sessões | *(definir localmente)* |

---

## 15. Executando o Banco de Dados

```bash
docker compose up -d
```

---

## 16. Executando o Backend

Na pasta `backend/`:

```bash
# Linux/macOS
./mvnw spring-boot:run

# Windows (PowerShell)
.\mvnw.cmd spring-boot:run
```

As migrações Flyway (`V1`, `V2`, `V3`) são aplicadas automaticamente na inicialização e a API fica disponível em `http://localhost:8080`.

---

## 17. Executando os Testes

Na pasta `backend/`:

```bash
# Todos os testes (unitários e de integração com PostgreSQL)
.\mvnw.cmd test

# Exemplo: apenas testes unitários dos agentes e orquestrador
.\mvnw.cmd test "-Dtest=RecoveryAgentTest,PaymentIntelligenceAgentTest,CustomerSupportAgentTest,ReconciliationAgentTest,AiOrchestratorTest"
```

> Os testes `*IntegrationTest` utilizam `@SpringBootTest` e requerem PostgreSQL acessível com as variáveis configuradas.

---

## 18. Coleção Postman

Importe o arquivo [Smart Billing AI.postman_collection.json](file:///c:/Users/Renan/Documents/smart-billing-ai/postman/Smart%20Billing%20AI.postman_collection.json) no Postman (7 módulos, 28 requisições):

1. Configure nas variáveis da Collection:
   - `baseUrl`: `http://localhost:8080`
   - `internalOperatorApiKey`: mesmo valor de `INTERNAL_OPERATOR_API_KEY` do `.env`.
2. Execute na ordem recomendada:
   - **Customers** -> crie um cliente e copie o `id` retornado para `customerId`.
   - **Invoices** -> crie uma fatura e copie o `id` para `invoiceId`.
   - **Payments** -> registre um pagamento (`paymentId`) e simule `APPROVED` ou `DECLINED`.
   - **Recovery** -> analise uma fatura vencida com saldo em aberto (`recommendationId`).
   - **Payment Intelligence** -> execute `/api/payment-intelligence/analyze` (o script de teste salva `reportId` automaticamente).
   - **Customer Support** -> execute `Create Support Session` (salva `supportSessionToken` automaticamente) e depois `Ask Customer Support Question`.
   - **Reconciliation** -> execute `Run Financial Reconciliation` (salva `reconciliationReportId` automaticamente) e consulte os relatórios.

---

## 19. Limitações Conhecidas

- Pagamentos simulados localmente, sem integração com gateways ou webhooks reais.
- Ausência de autenticação/autorização para usuários operadores internos (exceto `X-Internal-Api-Key` na emissão de sessões do suporte).
- Ausência de revogação de tokens HMAC de suporte antes da expiração e sem isolamento multi-tenant completo na plataforma.
- Customer Support Agent sem persistência de histórico de conversas (atendimento stateless por pergunta).
- Frontend ainda não implementado (`frontend/` vazio).

---

## 20. Evoluções Futuras

- Autenticação completa com Spring Security / JWT ou OAuth2/OIDC, controle de acesso por perfil (RBAC) e isolamento multi-tenant.
- Integração real com gateways de pagamento e processamento assíncrono via webhooks.
- Envio automatizado de notificações de cobrança (e-mail, WhatsApp) a partir das recomendações do Recovery Agent.
- Persistência de sessões e histórico de atendimento no Customer Support e implementação da interface web no diretório `frontend/`.
