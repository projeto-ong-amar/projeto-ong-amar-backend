# Reteste de nomes duplicados em produtos

O [comentário da issue #30](https://github.com/projeto-ong-amar/projeto-ong-amar-backend/issues/30#issuecomment-7099902967)
relata que o `PUT /produtos/{id}` devolveu HTTP 200 ao trocar o nome do
produto B pelo nome do produto A. O reteste de 22/11/2026 usou o front-end
`f5f4cf0` e o back-end `a0ae1ff`. Nesse commit, apenas o cadastro verificava
nomes duplicados. O [PR #38](https://github.com/projeto-ong-amar/projeto-ong-amar-backend/pull/38),
integrado em `bc20c6a`, aplicou à edição a verificação por nome de outro
produto ativo, excluindo o ID do próprio produto.

## Reteste de 04/12/2026

Foram usados JARs das duas versões no perfil `dev`, bancos separados no
MySQL 8.0.46 local e chamadas HTTP reais, com login de administrador e CSRF.
Em cada banco, foram cadastrados dois produtos ativos com nomes distintos.

| Operação | `a0ae1ff` (versão do relato) | `f4889e2` (`main` no reteste) |
| --- | --- | --- |
| `POST /produtos` com o nome de A | HTTP 409 | HTTP 409 com `Já existe um produto com esse nome!` |
| `PUT /produtos/{id de B}` com o nome de A e outra unidade | HTTP 200; `GET /produtos` mostrou A e B com o mesmo nome | HTTP 409 com a mesma mensagem do cadastro; `GET /produtos` confirmou que A e B conservaram seus dados |
| `PUT /produtos/{id de B}` mantendo o nome de B e alterando a unidade de `kg` para `UN` | — | HTTP 200; `GET /produtos` confirmou o mesmo nome e a nova unidade |

`ProdutoNomeIntegrationTest` já cobre a recusa no cadastro e na edição,
a preservação dos dados após a recusa e a edição mantendo o próprio nome.
O reteste confirma o comportamento da API local; a versão em produção e a
interface do front-end não foram verificadas. Se o defeito aparecer em outro
ambiente, confira se a API usada pelo front-end inclui o PR #38.
