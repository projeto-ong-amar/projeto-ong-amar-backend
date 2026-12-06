-- Carga complementar para o MySQL local de desenvolvimento (projeto_amar).
-- Executar com uma nova conexão do cliente mysql, sem --force:
--   set -a; source .env; set +a
--   MYSQL_PWD="$DB_PASSWORD" mysql -u "$DB_USER" -h 127.0.0.1 projeto_amar < docs/seed-dashboard-dezembro-2026.sql
--
-- Cinco entradas (144 no total), cinco saídas (64) e saldo de 80 nos
-- novos lotes. As saídas consomem apenas os lotes criados por esta carga.
-- As entradas marcadas identificam a carga em reexecuções.
-- Uma carga antiga tem apenas os motivos das saídas ajustados.

SET NAMES utf8mb4;

CREATE TEMPORARY TABLE verificacao_dezembro (
  bloqueio INT NOT NULL CHECK (bloqueio = 1),
  data_disponivel BOOLEAN NOT NULL CHECK (data_disponivel = TRUE),
  catalogo_disponivel BOOLEAN NOT NULL CHECK (catalogo_disponivel = TRUE)
);

CREATE TEMPORARY TABLE lotes_dezembro (
  produto VARCHAR(45) PRIMARY KEY,
  categoria VARCHAR(45) NOT NULL,
  entrada DATE NOT NULL,
  saida DATE NOT NULL,
  validade DATE NOT NULL,
  recebida INT NOT NULL,
  distribuida INT NOT NULL,
  motivo_saida VARCHAR(255) NOT NULL,
  produto_id INT,
  lote_id INT,
  CHECK (entrada <= saida AND saida <= validade),
  CHECK (distribuida > 0 AND recebida >= distribuida)
);

INSERT INTO lotes_dezembro
  (produto, categoria, entrada, saida, validade, recebida, distribuida, motivo_saida)
VALUES
  ('Arroz', 'ALIMENTOS', '2026-12-01', '2026-12-03', '2027-07-01', 40, 20,
   'Doação de cestas básicas para famílias atendidas'),
  ('Feijão', 'ALIMENTOS', '2026-12-01', '2026-12-03', '2027-06-01', 30, 12,
   'Doação de cestas básicas para famílias atendidas'),
  ('Macarrão', 'ALIMENTOS', '2026-12-02', '2026-12-04', '2027-05-02', 24, 10,
   'Doação para preparo de refeições em cozinha comunitária'),
  ('Sabonete', 'PRODUTOS DE HIGIENE', '2026-12-02', '2026-12-05', '2028-01-02', 32, 14,
   'Distribuição de kits de higiene para famílias atendidas'),
  ('Pasta de dente', 'PRODUTOS DE HIGIENE', '2026-12-03', '2026-12-06', '2028-02-03', 18, 8,
   'Doação de itens de higiene bucal para instituição parceira');

SET @motivo_entrada = '[MOCK 2026-12] Doação para a campanha de dezembro';
SET @motivo_saida = '[MOCK 2026-12] Distribuição da campanha de dezembro';
SET @bloqueio = GET_LOCK(CONCAT(DATABASE(), ':seed-dashboard-2026-12'), 10);

START TRANSACTION;

SET @aplicar = NOT EXISTS (
  SELECT 1 FROM movimentacao
  WHERE motivo IN (@motivo_entrada, @motivo_saida)
);

SET @usuario = (
  SELECT MIN(id) FROM usuario WHERE status = 'ATIVO' AND tipo_usuario = 'ADMINISTRADOR'
);

UPDATE lotes_dezembro AS lote
SET produto_id = (
  SELECT MIN(p.id) FROM produto AS p
  WHERE p.nome = lote.produto AND p.categoria = lote.categoria AND p.status = 'ATIVO'
);

-- Falhar antes das gravações se a carga não puder ser aplicada por inteiro.
SET @ultima_data = (SELECT MAX(saida) FROM lotes_dezembro);
SET @produtos_disponiveis = NOT EXISTS (
  SELECT 1 FROM lotes_dezembro WHERE produto_id IS NULL
);

INSERT INTO verificacao_dezembro
VALUES (
  @bloqueio,
  NOT @aplicar OR CURRENT_DATE() >= @ultima_data,
  NOT @aplicar OR (@usuario IS NOT NULL AND @produtos_disponiveis)
);

-- Capturar cada ID gerado sem depender de IDs consecutivos.
INSERT INTO produto_lote (quantidade, validade, data_entrada, fk_produto)
SELECT recebida - distribuida, validade, entrada, produto_id
FROM lotes_dezembro WHERE produto = 'Arroz' AND @aplicar;
UPDATE lotes_dezembro SET lote_id = LAST_INSERT_ID() WHERE produto = 'Arroz' AND @aplicar;

INSERT INTO produto_lote (quantidade, validade, data_entrada, fk_produto)
SELECT recebida - distribuida, validade, entrada, produto_id
FROM lotes_dezembro WHERE produto = 'Feijão' AND @aplicar;
UPDATE lotes_dezembro SET lote_id = LAST_INSERT_ID() WHERE produto = 'Feijão' AND @aplicar;

INSERT INTO produto_lote (quantidade, validade, data_entrada, fk_produto)
SELECT recebida - distribuida, validade, entrada, produto_id
FROM lotes_dezembro WHERE produto = 'Macarrão' AND @aplicar;
UPDATE lotes_dezembro SET lote_id = LAST_INSERT_ID() WHERE produto = 'Macarrão' AND @aplicar;

INSERT INTO produto_lote (quantidade, validade, data_entrada, fk_produto)
SELECT recebida - distribuida, validade, entrada, produto_id
FROM lotes_dezembro WHERE produto = 'Sabonete' AND @aplicar;
UPDATE lotes_dezembro SET lote_id = LAST_INSERT_ID() WHERE produto = 'Sabonete' AND @aplicar;

INSERT INTO produto_lote (quantidade, validade, data_entrada, fk_produto)
SELECT recebida - distribuida, validade, entrada, produto_id
FROM lotes_dezembro WHERE produto = 'Pasta de dente' AND @aplicar;
UPDATE lotes_dezembro SET lote_id = LAST_INSERT_ID()
WHERE produto = 'Pasta de dente' AND @aplicar;

INSERT INTO movimentacao (tipo, quantidade, data, motivo, fk_produto, fk_usuario)
SELECT 'ENTRADA', recebida, entrada, @motivo_entrada, produto_id, @usuario
FROM lotes_dezembro WHERE @aplicar;

INSERT INTO movimentacao (tipo, quantidade, data, motivo, fk_produto, fk_usuario)
SELECT 'SAIDA', distribuida, saida, @motivo_saida, produto_id, @usuario
FROM lotes_dezembro WHERE @aplicar;

INSERT INTO movimentacao_estoque (quantidade, fk_movimentacao, fk_produto_lote)
SELECT m.quantidade, m.id, lote.lote_id
FROM movimentacao AS m
JOIN lotes_dezembro AS lote ON lote.produto_id = m.fk_produto
WHERE @aplicar AND m.motivo IN (@motivo_entrada, @motivo_saida);

-- Trocar a marca das saídas somente quando o lote está ligado a uma entrada desta carga.
UPDATE movimentacao AS m
JOIN lotes_dezembro AS lote
  ON lote.produto_id = m.fk_produto AND lote.saida = m.data AND lote.distribuida = m.quantidade
JOIN movimentacao_estoque AS saida ON saida.fk_movimentacao = m.id
JOIN movimentacao_estoque AS recebimento ON recebimento.fk_produto_lote = saida.fk_produto_lote
JOIN movimentacao AS entrada
  ON entrada.id = recebimento.fk_movimentacao AND entrada.fk_produto = lote.produto_id
  AND entrada.data = lote.entrada AND entrada.quantidade = lote.recebida
SET m.motivo = lote.motivo_saida
WHERE m.tipo = 'SAIDA' AND m.motivo = @motivo_saida
  AND entrada.tipo = 'ENTRADA' AND entrada.motivo = @motivo_entrada;
SET @saidas_atualizadas = ROW_COUNT();

COMMIT;

DO RELEASE_LOCK(CONCAT(DATABASE(), ':seed-dashboard-2026-12'));
SELECT IF(@aplicar, 'Carga de dezembro aplicada', 'Carga de dezembro já existente') AS resultado,
       @saidas_atualizadas AS saidas_atualizadas;
