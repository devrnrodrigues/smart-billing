
# Smart Billing AI

Plataforma inteligente de gestão de cobranças recorrentes, pagamentos e recuperação de inadimplência, utilizando Inteligência Artificial para automatizar processos e gerar insights financeiros.

##  Contexto do Projeto

Este repositório é um **protótipo de estudo independente**, desenvolvido como preparação técnica para o processo seletivo de **Estágio em Desenvolvimento com IA (AI Engineer) na Bemobi**. 

A arquitetura foi inspirada nos desafios reais do modelo de negócios **B2B2C** de pagamentos recorrentes para serviços essenciais, explorando o uso de **agentes de IA (Gemini API)**, **orquestração determinística com regras de negócio**, **observabilidade** e **testes automatizados**.

> *Nota: Projeto exclusivamente educacional e sem vínculo oficial com a Bemobi.*

## Sobre o projeto

O Smart Billing AI é uma plataforma B2B desenvolvida para ajudar empresas a gerenciar seus clientes, faturas, pagamentos e processos de cobrança.

A solução utiliza agentes de Inteligência Artificial para analisar informações financeiras, identificar padrões de inadimplência, gerar recomendações e auxiliar na comunicação com clientes.

O objetivo é tornar a gestão de cobranças mais eficiente, automatizada e inteligente.

## Funcionalidades

### 1. Gestão de clientes e cobranças
- Cadastro, consulta, atualização e remoção de clientes.
- Gerenciamento de assinaturas.
- Criação e gerenciamento de faturas.
- Controle de vencimentos.
- Histórico de cobranças por cliente.

### 2. Gestão de pagamentos
- Registro de pagamentos e tentativas de transação.
- Simulação de pagamentos aprovados e recusados.
- Atualização automática do status das faturas.
- Identificação de faturas em atraso.
- Histórico de transações.

### 3. AI Recovery Agent
- Identificação de faturas vencidas.
- Análise do histórico de pagamentos.
- Classificação de risco de inadimplência.
- Geração de mensagens personalizadas de cobrança.
- Recomendação de estratégias de recuperação.

### 4. Dashboard e Analytics
- Visualização de receita recebida e pendente.
- Indicadores de inadimplência.
- Acompanhamento de faturas por status.
- Histórico de transações.
- Gráficos e indicadores financeiros.

## Arquitetura de Inteligência Artificial

O projeto utiliza uma arquitetura baseada em um AI Orchestrator, responsável por coordenar agentes especializados.

Os agentes utilizam modelos de linguagem para analisar informações e solicitar operações ao backend. As regras de negócio e as operações no banco de dados são executadas e validadas pela aplicação Java.

### Agentes planejados

- **Recovery Agent:** analisa inadimplência e gera estratégias personalizadas de cobrança.
- **Payment Intelligence Agent:** analisa transações e identifica padrões de comportamento de pagamento.
- **Customer Support Agent:** auxilia consumidores com dúvidas sobre faturas, vencimentos e pagamentos.
- **Reconciliation Agent:** identifica divergências entre pagamentos e faturas.

## Tecnologias utilizadas

| Tecnologia | Aplicação |
|---|---|
| Java 21 | Linguagem principal |
| Spring Boot | Desenvolvimento do backend |
| Spring Web | API REST |
| Spring Data JPA | Persistência de dados |
| PostgreSQL | Banco de dados |
| Flyway | Controle de migrações |
| Thymeleaf | Interface web |
| JavaScript | Interatividade da interface |
| Chart.js | Visualização de dados |
| Gemini API | Inteligência Artificial |
| JUnit 5 | Testes automatizados |
| Mockito | Testes de unidade |
| Maven | Gerenciamento de dependências |
| Docker | Containerização |

## Estrutura do projeto

```text
smart-billing-ai/
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/devrenanrodrigues/smartbillingai/
│   │   │       ├── customer/
│   │   │       ├── invoice/
│   │   │       ├── payment/
│   │   │       ├── recovery/
│   │   │       ├── analytics/
│   │   │       ├── ai/
│   │   │       └── config/
│   │   └── resources/
│   │       ├── db/migration/
│   │       ├── templates/
│   │       └── application.yml
│   └── test/
├── docker-compose.yml
├── pom.xml
└── README.md
```

## Status do projeto

- [ ] Configuração inicial do projeto
- [ ] Modelagem do banco de dados
- [ ] Gestão de clientes
- [ ] Gestão de faturas
- [ ] Gestão de pagamentos
- [ ] Integração com Gemini API
- [ ] Desenvolvimento do Recovery Agent
- [ ] Implementação do Dashboard
- [ ] Testes automatizados
- [ ] Documentação da API

## Melhorias futuras

- Integração com gateways de pagamento.
- Envio automatizado de cobranças por e-mail e WhatsApp.
- Implementação completa dos agentes especializados.
- Relatórios financeiros avançados.
- Sistema de assinaturas recorrentes.
- Monitoramento e observabilidade da aplicação.

## Autor

**Renan Rodrigues**

- Website: [devrenanrodrigues.com](https://devrenanrodrigues.com)
- GitHub: [GitHub](https://github.com/)

---

Desenvolvido como projeto de demonstração de conhecimentos em desenvolvimento backend, arquitetura de software e Inteligência Artificial.
