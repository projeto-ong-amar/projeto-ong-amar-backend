# Reteste da data na edição de entradas e saídas

O [comentário que motivou a reabertura da issue #31](https://github.com/projeto-ong-amar/projeto-ong-amar-backend/issues/31#issuecomment-7099902956)
registra que o PUT da entrada 78 e o da saída 79 devolveram HTTP 200 com
`data: 2026-11-22` após receberem `2026-11-21`. O QA de 22/11/2026
usou o front-end `f5f4cf0` e o back-end `a0ae1ff`, que ainda não incluía
o [PR #39](https://github.com/projeto-ong-amar/projeto-ong-amar-backend/pull/39).
Nesse commit, as rotinas de edição não atualizavam a data da movimentação.
O PR #39, integrado em `11d94b8`, passou a gravar `dataEntrada` e `dataSaida`
nos respectivos fluxos.

## Reteste de 04/12/2026

Foram usados JARs no perfil `dev`, bancos separados no MySQL 8.0.46 e
chamadas HTTP reais, com autenticação de administrador e CSRF. Em cada
versão foram criadas uma entrada e uma saída com data `2026-11-22` para
um produto de teste. Cada fluxo enviou `2026-11-21` no PUT, primeiro
mantendo a quantidade e depois alterando-a. A data foi conferida no
campo `data` da resposta, em `dataHora` no GET do histórico e na tabela
`movimentacao` do MySQL.

| Versão do back-end | Entrada (`dataEntrada`) | Saída (`dataSaida`) |
| --- | --- | --- |
| `a0ae1ff` (versão do relato) | PUT 200, com `2026-11-22` na resposta, no histórico e no MySQL | PUT 200, com `2026-11-22` na resposta, no histórico e no MySQL |
| `f05b4c3` (`main` no reteste) | PUT 200, com `2026-11-21` na resposta, no histórico e no MySQL | PUT 200, com `2026-11-21` na resposta, no histórico e no MySQL |

A alteração de quantidade foi confirmada nas duas versões.
O teste de regressão `ResponsavelMovimentacaoIntegrationTest#edicaoDeDataPersisteNoHistorico`,
incluído no PR #39, também verifica os fluxos com administrador e voluntário,
incluindo o histórico, o estoque e a preservação do autor original.

Para verificar outro ambiente, confirme que a API usada pelo front-end
inclui o PR #39. Envie uma data diferente no PUT e confira o mesmo valor
no registro correspondente em `GET /movimentacao/entrada/historico` ou
`GET /movimentacao/saida/historico`. O reteste confirma o comportamento do
back-end local; a interface e o ambiente de produção não foram retestados.
