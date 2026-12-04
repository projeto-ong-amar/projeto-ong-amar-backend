# Reteste da validade na edição de entradas

O [comentário da issue #42](https://github.com/projeto-ong-amar/projeto-ong-amar-backend/issues/42#issuecomment-7099903101)
registra o campo vazio na edição da entrada 78 no QA de 22/11/2026, com o
front-end `f5f4cf0` e o back-end `a0ae1ff`. O histórico respondia HTTP 200,
mas essa versão do back-end ainda não incluía `dataValidade` no JSON. O
[PR #43](https://github.com/projeto-ong-amar/projeto-ong-amar-backend/pull/43),
integrado em `d2c8faf`, passou a buscar a validade do lote já persistida.

## Reteste de 04/12/2026

Ambiente local com JARs no perfil `dev`, MySQL 8.0.46 isolado e Chrome via
Playwright, com sessão de administrador e chamadas reais à API. Foram
criadas entradas de teste; o banco do QA anterior não foi usado.

| Versão ou fluxo | Resultado observado |
| --- | --- |
| Back-end `a0ae1ff`, entrada criada com validade `2027-01-01` | MySQL guardou a validade no lote; o histórico respondeu HTTP 200 sem a chave `dataValidade`. |
| Back-end `dd27fb6` e front-end `e7260df`: **Gerenciar Entrada → Última Entrada Realizada → Editar** | Modal abriu com `2027-01-01`. A quantidade mudou de 10 para 11; o PUT retornou 200 sem redigitar a validade. |
| Mesma combinação: **Gerenciar Entrada → Histórico → Editar** | Modal abriu com `2027-01-01`. A quantidade mudou de 11 para 12; o PUT retornou 200 e a consulta seguinte e o MySQL confirmaram a validade preservada. |
| Entrada criada pela API sem validade | Histórico HTTP 200 com `dataValidade: null`; o modal abriu vazio. A interface ainda exige uma data para salvar esse caso, embora a API aceite `null`. |

Para verificar outro ambiente, confirme que o artefato do back-end inclui o
PR #43 e que `VITE_API_URL` aponta para ele. Na aba **Rede** do navegador,
abra a resposta de `GET /movimentacao/entrada/historico` e confira o valor
no registro editado. Em seguida, abra os dois modais, altere apenas a
quantidade e confira que o PUT envia a mesma validade, sem redigitação.
O reteste acima não verifica a versão em produção.

Em `e7260df`, `npm test -- tests/editar-historico.test.jsx` teve duas
falhas e um caso aprovado. Os testes com falha procuram IDs como
`edit-produto` e `edit-motivo`, enquanto os modais do histórico usam o
prefixo `hist-edit-`. O reteste no navegador acima usou os campos pelos
rótulos e validou os dois fluxos de entrada com a API real.
