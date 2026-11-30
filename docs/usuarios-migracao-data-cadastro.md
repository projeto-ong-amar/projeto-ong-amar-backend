# Correção da migração de data de cadastro

## Diagnóstico

A alteração `fe9b599` adicionou `Usuario.dataCadastro` com `nullable = false`.
Em banco MySQL já populado, `ddl-auto=update` gerava:

```sql
ALTER TABLE usuario ADD COLUMN data_cadastro DATETIME(6) NOT NULL;
```

Sem uma data para os registros existentes, o MySQL em modo estrito rejeitou o
DDL com `Incorrect datetime value: '0000-00-00 00:00:00'`. A coluna permaneceu
ausente e a consulta do `AdminInitializer` encerrou a aplicação com
`Unknown column 'u1_0.data_cadastro'`. O `BUILD SUCCESS` do Maven nesse log não
significa que o servidor permaneceu funcionando.

`@PrePersist` só é executado para novos usuários, não para a atualização do
esquema nem para usuários carregados do banco.

## Solução

- Coluna nullable para preservar a ausência de uma data histórica conhecida.
- Novos usuários continuam recebendo a data no `@PrePersist`.
- `updatable = false` continua impedindo reescrita da data por edição.
- SQL de criação alinhado ao mapeamento, sem default que invente datas antigas.
- Removido `ADD COLUMN IF NOT EXISTS`, incompatível com MySQL 8.

Não é necessário apagar dados ou desabilitar o modo estrito. Com a configuração
de desenvolvimento atual, reiniciar o backend corrigido adiciona a coluna.
Não foram executadas alterações no banco local da aplicação.

## Validação em 23/11/2026

- Regressão reproduzida antes da correção em H2 e MySQL 8.4.13 descartável,
  com `STRICT_TRANS_TABLES`, `NO_ZERO_DATE` e `NO_ZERO_IN_DATE`. O MySQL
  apresentou o mesmo DDL e erro de data zero do log em MySQL 8.0.46.
- Após a correção, `UsuarioSchemaMigrationTest` passou no MySQL descartável:
  migra tabela com usuário existente, preserva nome/senha/data desconhecida,
  persiste data para novo usuário, edita e reinicializa o Hibernate sem
  alterar as datas.
- O mesmo teste usa H2 por padrão; para repetir em um banco MySQL **descartável
  vazio**, definir `test.usuario.jdbc.url`, `test.usuario.jdbc.user` e
  `test.usuario.jdbc.password` ao executar `mvn -Dtest=UsuarioSchemaMigrationTest test`.
  Não apontar o teste para banco com dados reais.
- `mvn -q -Dtest=UsuarioSchemaMigrationTest,UsuarioControllerTest,UsuarioServiceTest test`:
  29 testes aprovados, incluindo listagem de usuário legado com data nula.
- `schema.sql` executado integralmente no MySQL descartável sem erros.
- `mvn -q test`: 257 testes, 252 aprovados e 5 falhas de dashboard (403 em
  vez de 200). `mvn -q -Dtest=DashboardKpisIntegrationTest test` reproduziu as
  mesmas 5 falhas no worktree isolado da base `0a5ece5`.

O banco original não foi migrado durante a validação. A inicialização completa
da aplicação nesse banco deve ser confirmada após reiniciar o ambiente local.
