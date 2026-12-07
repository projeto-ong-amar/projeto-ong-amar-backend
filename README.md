<div align="center">

<img src="src/main/resources/static/logo-amar.png" alt="ONG AMAR Logo" width="120">

# Projeto AMAR Backend

**Sistema Inteligente de Gestao de Doacoes para ONGs.**

Gerenciamento de estoque com rotatividade FIFO, relatorios inteligentes via IA e geracao de PDF profissional.

<img src="https://img.shields.io/badge/Java-21-ED8B00?style=flat&logo=openjdk&logoColor=white" alt="Java 21">
<img src="https://img.shields.io/badge/Spring_Boot-4.0-6DB33F?style=flat&logo=springboot&logoColor=white" alt="Spring Boot">
<img src="https://img.shields.io/badge/MySQL-8.0-4479A1?style=flat&logo=mysql&logoColor=white" alt="MySQL">
<img src="https://img.shields.io/badge/Spring_AI-Gemini-4285F4?style=flat&logo=google&logoColor=white" alt="Spring AI + Gemini">
<img src="https://img.shields.io/badge/License-MIT-yellow?style=flat" alt="MIT">

</div>

---

Gerenciamento de estoque completo para uma ONG, com controle de lotes, rotatividade FIFO, autenticacao JWT por cookies, relatorios inteligentes gerados por IA (Google Gemini) e exportacao em PDF com branding profissional. Projetado para voluntarios e administradores, com fallback deterministico quando a IA nao esta disponivel.

## Features

| Feature | Description |
|---|---|
| **Gestao de Estoque** | CRUD de produtos e lotes com categorias fixas, quantidades, validades e datas de entrada |
| **Rotatividade FIFO** | Saidas consomem automaticamente os lotes com menor validade primeiro |
| **Controle de Movimentacoes** | Entrada (doacao recebida), Saida (distribuicao) e Perda (avaria) com registro por lote |
| **Relatorios IA** | Analises inteligentes geradas pelo Google Gemini a partir dos dados reais do banco |
| **Exportacao PDF** | Relatorios formatados com logo da ONG, watermark, cards de prioridade e paginacao |
| **Fallback Inteligente** | Quando a IA falha ou excede quota, um relatorio deterministico e gerado automaticamente |
| **Autenticacao JWT** | Login via HttpOnly cookies com SameSite=Strict, tambem suporta header Bearer |
| **Controle de Acesso** | Roles: ADMINISTRADOR (acesso total) e VOLUNTARIO (acesso limitado) |
| **Soft-Delete** | Usuarios e produtos nunca sao removidos — apenas desativados |
| **Documentacao Swagger** | API documentada com OpenAPI 3, acessivel em `/swagger-ui` |
| **Validacao Multi-Camada** | Respostas da IA sao validadas contra os dados reais antes de serem retornadas |

## Alteração de senha (BUG-03)

- Login e `GET /usuarios/me` retornam o identificador no campo `id` (não `userId`).
- Administradores e voluntários alteram a própria senha via `PATCH /usuarios/me/senha`:

```json
{"senhaAtual":"Senha@123","novaSenha":"NovaSenha@1"}
```

Envie o cookie de autenticação e, com CSRF habilitado, o cookie `XSRF-TOKEN` e o header
`X-XSRF-TOKEN` obtidos em `GET /csrf`. A nova senha deve ter de 8 a 25 caracteres,
incluindo maiúscula, minúscula, número e caractere especial dentre `@$!%*?&`.
Senha atual incorreta ou dados inválidos retornam `400`; sucesso retorna `204` e
invalida todas as sessões e tokens de recuperação da conta. Faça login novamente.

`PUT /usuarios/{id}` continua restrito a administradores, mas não altera senhas:
omita o campo `senha` (um valor não nulo é rejeitado com `400`).
O fluxo de recuperação por e-mail continua disponível para quem esqueceu a senha.

## Datas das movimentações (BUG-09)

Os POSTs e PUTs de `/movimentacao/entrada` e `/movimentacao/saida` retornam
**400** se `dataEntrada` ou `dataSaida` for futura, nula ou inválida.
As datas são obrigatórias e comparadas com o dia atual do servidor.
Na entrada, `dataValidade` continua opcional, mas, quando informada, deve ser
igual ou posterior a `dataEntrada`. Entradas históricas podem ter validade
no passado, desde que respeitem essa relação.

O consumidor deve corrigir datas inconsistentes antes de reenviar. Requisições
rejeitadas não alteram movimentações nem estoque. Não há correção automática
de registros antigos; ao editá-los, envie datas válidas.

## Validade no histórico de entrada (BUG-08)

`GET /movimentacao/entrada/historico` devolve `dataValidade` no formato
`yyyy-MM-dd`, ou `null` se a entrada não tiver lote vinculado ou validade.
No histórico de saída, o campo vem como `null`.
Veja o [reteste da issue #42](docs/bug-08-reteste.md) para confirmar se o
ambiente integrado está servindo esse contrato.

## Responsável das movimentações (BUG-05 e BUG-06)

Nos POSTs de `/movimentacao/entrada`, `/movimentacao/saida` e
`/movimentacao/perda`, o responsável é sempre o usuário da sessão autenticada.
Nos PUTs correspondentes, o responsável original é preservado, mesmo quando
outro usuário edita o registro.

O histórico também mantém o nome de quem registrou a movimentação, inclusive
após alterações de quantidade e motivo. O campo de responsável identifica o
autor original, não o último editor; não há um campo separado para o editor.

O campo legado `fkUsuario` é opcional, está depreciado no Swagger e é ignorado
em ambos os casos. O front-end pode removê-lo dos corpos das requisições.
As regras atuais de acesso às movimentações não foram alteradas.

## Respostas de erro (BUG-11)

Erros tratados pela API retornam o status HTTP original, uma mensagem segura em
`message` e uma lista `erros` (vazia quando não há validação por campo):

```json
{
  "status": 400,
  "message": "Confira os campos informados",
  "erros": [{"campo": "nome", "mensagem": "O campo é obrigatório"}]
}
```

O front-end pode exibir `erros[].mensagem` junto aos campos e usar `message` como
resumo. JSON malformado, números fora do intervalo, datas e tipos inválidos
retornam `400` com orientação genérica, sem repetir o conteúdo recebido.
Mensagens e status das exceções de negócio são preservados (por exemplo, nome
duplicado retorna `409`). Erros inesperados retornam `500` com mensagem genérica.
Respostas já produzidas pelos controllers e filtros de segurança mantêm seus
contratos, como `mensagem` no login e na troca de senha.

Erros de estoque insuficiente mantêm `400`, `message: "Estoque insuficiente"` e
`erros: []`, acrescentando o campo numérico `estoqueDisponivel`. O front-end pode
usá-lo para orientar a correção da quantidade, sem interpretar mensagens internas.
Na edição de saída, esse valor inclui a quantidade da saída original devolvida
para o cálculo (limite total da nova saída), não apenas o saldo atual dos lotes.
A requisição rejeitada não altera a movimentação nem o estoque.

Stack traces, classes de exceção e valores rejeitados não são enviados.
O fallback do servidor em `/error` também omite trace, exceção, mensagem interna
e erros de binding, mesmo com `?trace=true` ou DevTools. Não habilite essas
opções por variáveis de ambiente ou configurações específicas de perfil.
Os testes verificam separadamente a configuração efetiva dos arquivos dos perfis
`dev` e `prod`, além dos handlers e do fallback HTTP. Isso não substitui verificar
as variáveis e configurações externas do ambiente implantado; o relato de QA da
issue #33 confirmou exposição apenas no `dev` da versão histórica `a0ae1ff`,
anterior à correção do PR #41, não em produção.

### Data de cadastro de usuários e bancos existentes

`GET /usuarios` retorna `dataCadastro` para novos usuários. Usuários anteriores
à introdução da coluna podem retornar `null` (data histórica desconhecida);
o consumidor deve exibir, por exemplo, “Não informada”, sem converter `null`
em uma data. Novos cadastros recebem a data automaticamente e edições não
reescrevem esse valor.

Em desenvolvimento, `spring.jpa.hibernate.ddl-auto=update` adiciona a coluna
nullable sem apagar usuários. Reinicie o backend com esta versão para corrigir
a falha `Unknown column 'u1_0.data_cadastro'`. Não recrie o banco, não desative
o modo estrito do MySQL e não preencha datas desconhecidas com datas fictícias.

Para ambientes com migração manual, após backup e confirmação de que a coluna
ainda não existe, o DDL equivalente é:

```sql
ALTER TABLE usuario ADD COLUMN data_cadastro DATETIME(6) NULL DEFAULT NULL;
```

`schema.sql` é referência para criação, não uma migração de bancos existentes.
A sintaxe `ADD COLUMN IF NOT EXISTS` foi removida por não ser suportada no
MySQL 8. Se a coluna já existe com outra definição, revise o esquema antes de
aplicar qualquer alteração manual.

### Reutilização de e-mail de usuários excluídos

A exclusão mantém o usuário inativo e seu histórico. O mesmo e-mail pode ser
reutilizado no cadastro ou na edição, desde que não exista outra conta ativa
com aquele endereço.

Para atualizar um banco existente, faça backup e retire de serviço todas as
instâncias antigas do backend. Confira se `SHOW INDEX FROM usuario` mostra o
índice único global `email` e se não há status legados a revisar:

```sql
SELECT id, status FROM usuario
WHERE status IS NULL OR BINARY status NOT IN ('ATIVO', 'INATIVO');
```

Com a nova versão pronta para subir, aplique uma vez
[`docs/migracao-email-usuarios-ativos.sql`](docs/migracao-email-usuarios-ativos.sql)
no banco correto e inicie somente a nova versão. O `ddl-auto=update` não substitui
essa migração. Instalações criadas pelo novo `schema.sql` já têm o índice correto.
As sessões anteriores à atualização exigem novo login. Não volte para a versão
antiga com o banco já permitindo e-mails repetidos: ela busca usuários por e-mail
sem distinguir entre ativos e inativos.

## Quick Start

### Pre-requisitos

- JDK 21
- MySQL 8+ rodando localmente
- Chave de API do Google Gemini (opcional — funcionalidades de IA desativadas sem ela)

### Configuracao

```bash
cp .env.example .env      # preencha as variaveis de ambiente
```

Os alertas usam um SMTP Gmail configurado separadamente por `ALERT_MAIL_*`. A recuperação de senha continua usando as variáveis originais `MAIL_*`.

### Variaveis de Ambiente

| Variavel | Obrigatoria | Descricao |
|---|---|---|
| `DB_URL` | Sim | URL JDBC do MySQL (ex: `jdbc:mysql://localhost:3306/projeto_amar`) |
| `DB_USER` | Sim | Usuario do MySQL |
| `DB_PASSWORD` | Sim | Senha do MySQL |
| `JWT_SECRET` | Sim | Chave Base64 para assinatura HMAC (>= 32 bytes) |
| `JWT_VALIDITY` | Nao | Validade do token em segundos (padrao: 86400 = 24h) |
| `SECURITY_PEPPER` | Sim | Pepper secreto para hash de senhas |
| `GEMINI_API_KEY` | Nao | Chave de API do Google Gemini |
| `GEMINI_MODEL` | Nao | Modelo de IA (padrao: `gemini-3.6-flash`) |
| `MAIL_FROM` | Sim | Remetente SMTP usado exclusivamente na recuperacao de senha |
| `MAIL_HOST` | Sim | Host SMTP usado exclusivamente na recuperacao de senha |
| `MAIL_PORT` | Nao | Porta SMTP (padrao: `587`) |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | Sim | Credenciais SMTP da recuperacao de senha |
| `ALERT_MAIL_HOST` | Para envio de alertas | Host SMTP de alertas (padrão: `smtp.gmail.com`) |
| `ALERT_MAIL_PORT` | Não | Porta SMTP de alertas (padrão: `587`, com STARTTLS) |
| `ALERT_MAIL_USERNAME` | Para envio de alertas | Conta Gmail usada para enviar os alertas |
| `ALERT_MAIL_PASSWORD` | Para envio de alertas | Senha de app do Gmail; não use a senha normal da conta |
| `ALERT_MAIL_FROM` | Para envio de alertas | Endereço Gmail autenticado, por exemplo `alertas@gmail.com` |
| `ALERTS_EXPIRY_CRON` | Nao | Agendamento do resumo diario de vencimentos (padrao: `0 0 8 * * *`) |
| `ALERTS_TIME_ZONE` | Nao | Fuso do agendamento (padrao: `America/Sao_Paulo`) |

### Executar

Em um MySQL novo, execute `src/main/resources/schema.sql` antes de iniciar o
backend para criar as tabelas e a restrição de e-mail ativo.

```bash
# Windows (PowerShell — carrega .env automaticamente)
.\run.ps1

# Ou via Maven diretamente
.\mvnw.cmd spring-boot:run

# Build e executar JAR
.\mvnw.cmd clean package
java -jar target\projeto-amar-0.0.1-SNAPSHOT.jar
```

### Testes

```bash
.\mvnw.cmd test                              # executar todos os testes (H2 in-memory)
.\mvnw.cmd test -Pcoverage-80                # forcar cobertura minima de 80% nos services
.\mvnw.cmd jacoco:check -Pcoverage-70        # verificar limiar de cobertura
```

## Endpoints

| Metodo | Rota | Autenticacao | Descricao |
|---|---|---|---|
| POST | `/usuarios/cadastrar` | ADMINISTRADOR | Cadastrar usuario |
| POST | `/usuarios/login` | Publico | Login (retorna JWT em cookie) |
| POST | `/usuarios/logout` | Publico | Limpar cookie de autenticacao |
| GET | `/usuarios` | ADMINISTRADOR | Listar usuarios |
| PUT | `/usuarios/{id}` | ADMINISTRADOR | Atualizar usuario |
| DELETE | `/usuarios/{id}` | ADMINISTRADOR | Desativar usuario |
| GET/PUT | `/configuracoes/preferencias-notificacao` | Autenticado | Ler/atualizar preferencias de e-mail do usuario autenticado |
| GET/PUT | `/configuracoes/metricas` | Autenticado | Ler/atualizar limites e periodos globais do sistema |
| POST | `/produtos` | ADMINISTRADOR | Cadastrar produto |
| GET | `/produtos` | Autenticado | Listar produtos |
| PUT | `/produtos/{id}` | ADMINISTRADOR | Atualizar produto |
| DELETE | `/produtos/{id}` | ADMINISTRADOR | Desativar produto |
| GET | `/dashboard/estoque-atual-por-produto` | Autenticado | Listar produtos ativos, categorias e quantidades atuais em estoque |
| GET | `/dashboard/kpi-vencimento-7-dias` | Autenticado | Somar unidades de produtos ativos que vencem de hoje ate hoje + 7 dias (inclusive) |
| GET | `/dashboard/kpi-estoque-baixo?limite=10` | Autenticado | Somar unidades de produtos ativos cujo estoque total e menor que o limite positivo obrigatorio |
| GET | `/dashboard/kpi-doacoes-semana` | Autenticado | Contar registros de entrada de segunda-feira ate hoje (inclusive), pela data da movimentacao |
| GET | `/dashboard/kpi-sem-movimentacao-60-dias` | Autenticado | Somar estoque de produtos ativos sem movimentacao de hoje - 59 dias ate hoje, incluindo produtos nunca movimentados |
| GET | `/dashboard/modal-kpi-risco-vencimento` | Autenticado | Listar lotes ativos em estoque dentro do periodo de risco configurado |
| GET | `/categoria` | Autenticado | Listar valores fixos para o select de categorias |
| POST | `/movimentacao/entrada` | Autenticado | Registrar entrada de estoque |
| PUT | `/movimentacao/entrada/{id}` | Autenticado | Atualizar entrada |
| DELETE | `/movimentacao/entrada/{id}` | Autenticado | Remover entrada |
| GET | `/movimentacao/entrada/historico` | Autenticado | Historico paginado de entradas |
| POST | `/movimentacao/saida` | Autenticado | Registrar saida (FIFO) |
| PUT | `/movimentacao/saida/{id}` | Autenticado | Atualizar saida |
| DELETE | `/movimentacao/saida/{id}` | Autenticado | Remover saida |
| GET | `/movimentacao/saida/historico` | Autenticado | Historico paginado de saidas |
| POST | `/movimentacao/perda` | Autenticado | Registrar perda |
| PUT | `/movimentacao/perda/{id}` | Autenticado | Atualizar perda |
| POST | `/assistente/relatorio/entradas` | ADMINISTRADOR | Relatorio IA: historico de entradas (texto) |
| POST | `/assistente/relatorio/saidas` | ADMINISTRADOR | Relatorio IA: historico de saídas (texto) |
| POST | `/assistente/relatorio/desempenho-geral` | ADMINISTRADOR | Relatorio IA: desempenho geral (texto) |
| POST | `/assistente/relatorio/produtos-cadastrados` | ADMINISTRADOR | Relatorio IA: produtos cadastrados (texto) |
| POST | `/assistente/relatorio/entradas/preview` | ADMINISTRADOR | Preview JSON (tela) do relatório de entradas |
| POST | `/assistente/relatorio/saidas/preview` | ADMINISTRADOR | Preview JSON (tela) do relatório de saídas |
| POST | `/assistente/relatorio/desempenho-geral/preview` | ADMINISTRADOR | Preview JSON (tela) do desempenho geral |
| POST | `/assistente/relatorio/produtos-cadastrados/preview` | ADMINISTRADOR | Preview JSON (tela) de produtos cadastrados |
| POST | `/assistente/relatorio/*/pdf` | ADMINISTRADOR | Versão PDF de qualquer relatório |

## Architecture

```mermaid
graph TD
    Client["Frontend / Consumidor"] --> Controllers

    subgraph Controllers["Controller Layer"]
        UC["UsuarioController"]
        PC["ProdutoController"]
        CC["CategoriaController"]
        MC["MovimentacaoController"]
        AC["AssistenteController"]
    end

    Controllers --> Services

    subgraph Services["Service Layer"]
        US["UsuarioService"]
        PS["ProdutoService"]
        MS["MovimentacaoService"]
        AS["AssistenteService"]
        FS["AssistenteFallbackService"]
        VS["AssistenteIaResponseValidatorService"]
        PDS["PdfService"]
    end

    Services --> Repos

    subgraph Repos["Repository Layer (Spring Data JPA)"]
        UR["UsuarioRepository"]
        PR["ProdutoRepository"]
        MR["MovimentacaoRepository"]
        PLR["ProdutoLoteRepository"]
    end

    Repos --> DB[("MySQL")]

    AS -->|"Spring AI"| Gemini[("Google Gemini")]
    AS -->|"quota 429"| FS
    AS -->|"resposta invalida"| VS
    VS -->|"fallback"| FS
    PDS -->|"OpenPDF"| PDF["PDF Report"]

    subgraph Security["Security"]
        AF["AutenticacaoFilter"]
        AP["AutenticacaoProvider"]
        JT["GerenciadorTokenJwt"]
        PE["PepperPasswordEncoder"]
    end

    Security --> US
```

### Camadas

| Camada | Responsabilidade |
|---|---|
| **Controller** | Endpoints REST, validacao de entrada, mapeamento HTTP |
| **Service** | Logica de negocio, orquestracao, regras de estoque |
| **Repository** | Consultas JPA, queries customizadas, agregacoes |
| **Config** | Seguranca JWT, CORS, inicializacao do admin padrao |
| **Mapper** | Conversao Entity <-> DTO |
| **Exception** | Excecoes de dominio organizadas por entidade |

### Comportamento do Cache IA

Quando a IA responde corretamente, a resposta e validada multi-camada antes de ser retornada. Quando a IA falha:

| Falha | Comportamento |
|---|---|
| Quota excedida (HTTP 429) | Fallback deterministico com aviso de indisponibilidade |
| Resposta nao aderente | Fallback gera relatorio estruturado a partir dos dados brutos |
| Resposta validada | PDF exibe banner laranja indicando modo fallback |

## Tech Stack

| Componente | Tecnologia |
|---|---|
| Linguagem | Java 21 |
| Framework | Spring Boot 4.0.5 |
| Build | Maven (wrapper) |
| ORM | Spring Data JPA + Hibernate |
| Banco de Dados | MySQL 8 (producao) / H2 (testes) |
| Seguranca | Spring Security + JWT (jjwt 0.12.5) |
| Senhas | Argon2 + HMAC-SHA256 pepper |
| IA | Spring AI 2.0 + Google Gemini (`gemini-3.6-flash`) |
| PDF | OpenPDF (LibrePDF) 1.3.39 |
| Documentacao | SpringDoc OpenAPI 2.5.0 |
| Testes | JUnit 5 + Mockito |
| Cobertura | JaCoCo 0.8.12 |

## Project Structure

```
projeto-ong-amar-backend/
├── src/main/java/school/sptech/projeto_amar/
│   ├── ProjetoAmarApplication.java
│   ├── config/
│   │   ├── SecurityConfiguracao.java         # Spring Security + CORS + endpoints
│   │   ├── AutenticacaoFilter.java           # JWT filter (cookie + header)
│   │   ├── AutenticacaoProvider.java         # Custom authentication provider
│   │   ├── GerenciadorTokenJwt.java          # JWT generation/validation
│   │   ├── PepperPasswordEncoder.java        # Argon2 + HMAC-SHA256 pepper
│   │   └── AdminInitializer.java             # Seeds default admin on first run
│   ├── domain/
│   │   ├── Usuario.java                      # User entity
│   │   ├── Produto.java                      # Product entity
│   │   ├── enums/Categoria.java              # Fixed category enum
│   │   ├── ProdutoLote.java                  # Batch tracking (qty, expiry)
│   │   ├── Movimentacao.java                 # Stock movement
│   │   ├── MovimentacaoEstoque.java          # Movement-to-batch join
│   │   └── enums/                            # TipoUsuario, TipoMovimentacao
│   ├── repository/                           # Spring Data JPA interfaces
│   ├── service/
│   │   ├── MovimentacaoService.java          # FIFO stock logic
│   │   ├── AssistenteService.java            # AI report generation
│   │   ├── AssistenteFallbackService.java    # Deterministic fallback
│   │   ├── AssistenteIaResponseValidatorService.java  # AI validation
│   │   └── PdfService.java                   # PDF generation
│   ├── controller/                           # REST endpoints
│   ├── dto/                                  # Request/Response records
│   ├── mapper/                               # Entity <-> DTO mapping
│   ├── exception/                            # Domain exceptions by entity
│   └── event/
│       └── PdfRelatorioPageEvent.java        # PDF header/watermark/footer
├── src/main/resources/
│   ├── application.properties                # Config (env var placeholders)
│   ├── schema.sql                            # MySQL DDL
│   └── static/logo-amar.png                  # NGO logo for PDFs
├── src/test/                                 # JUnit 5 + Mockito tests (H2)
├── .env.example                              # Environment template
├── run.ps1                                   # PowerShell launcher
└── pom.xml                                   # Maven config
```

### Schema do Banco

```
              produto ──< produto_lote
                              │
usuario ──< movimentacao ──< movimentacao_estoque >──┘
```

O fluxo de categorias nao depende mais de uma tabela `categoria`. O campo
`produto.categoria` armazena os valores fixos `ALIMENTOS` e `PRODUTOS DE HIGIENE`.

### Categorias no frontend

O select deve enviar o valor da categoria diretamente no cadastro ou atualizacao
de produtos, substituindo o antigo campo `fkCategoria`:

```json
{"nome":"Arroz","unidadeMedida":"kg","categoria":"ALIMENTOS"}
```

Para produtos de higiene, use `"categoria":"PRODUTOS DE HIGIENE"` (com espacos).
`GET /categoria` retorna `["ALIMENTOS","PRODUTOS DE HIGIENE"]`, caso o frontend
queira carregar as opcoes pela API. Nao existem mais endpoints de cadastro,
edicao ou exclusao de categorias.

Requests e responses de produtos usam a categoria como string, nao como objeto
com ID. O filtro `GET /produtos?categoria=ALIMENTOS` usa os mesmos valores.
Valores desconhecidos sao rejeitados; categoria e unidade de medida podem ser
`null`, conforme o schema. Nome e unidade de medida possuem limite de 45 caracteres.
`dataCadastro` foi removido do fluxo de produtos porque a coluna nao existe mais.
Dashboard e relatorios mantem os nomes de exibicao das categorias.

Preferencias, configuracoes e autenticacao nao foram alteradas nesta adaptacao.
`schema.sql` nao migra bancos existentes: antes de usar um banco antigo, converta
as categorias para o ENUM e remova a antiga constraint/coluna `fk_categoria`
e a coluna `data_cadastro`, preservando os dados necessarios em backup.

## API Documentation

A documentacao interativa da API esta disponivel via Swagger UI:

```
http://localhost:8080/swagger-ui
http://localhost:8080/v3/api-docs
```

### Notificacoes por e-mail

As preferencias de notificacao sao individuais por usuario e ficam no backend. O SMTP separado de alertas envia avisos de estoque baixo, risco de vencimento e novas movimentacoes `ENTRADA`/`SAIDA`; `PERDA` reavalia o estoque baixo, mas nao e tratada como uma nova saida. Os alertas sao enfileirados depois do commit e processados em segundo plano, sem segurar a resposta HTTP da movimentacao. O alerta de estoque baixo e enviado na transicao para abaixo do limite configurado. O resumo de risco de vencimento e verificado diariamente no horario definido por `ALERTS_EXPIRY_CRON`.

Configure uma senha de app do Gmail nas variaveis `ALERT_MAIL_*`. A recuperacao de senha continua usando a configuracao SMTP `MAIL_*`, sem alteracoes.

Para o passo a passo de configuração e uso, consulte [`docs/README_NOTIFICACOES_GMAIL.md`](docs/README_NOTIFICACOES_GMAIL.md).

## License

MIT
