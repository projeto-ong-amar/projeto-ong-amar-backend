-- MySQL 8, executado uma vez no banco existente durante a atualização da aplicação.
-- Preserva o charset e a collation da coluna email usada pelo índice anterior.
SELECT CHARACTER_SET_NAME, COLLATION_NAME INTO @email_charset, @email_collation
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'usuario' AND COLUMN_NAME = 'email';

SET @migracao_email_ativo = CONCAT(
  'ALTER TABLE usuario ',
  'ADD COLUMN email_ativo VARCHAR(255) CHARACTER SET ', @email_charset,
  ' COLLATE ', @email_collation,
  ' GENERATED ALWAYS AS (CASE WHEN status = ''ATIVO'' THEN email END) VIRTUAL, ',
  'ADD UNIQUE KEY uk_usuario_email_ativo (email_ativo), ',
  'ADD KEY idx_usuario_email_status (email, status), ',
  'DROP INDEX email'
);
PREPARE migracao_email_ativo FROM @migracao_email_ativo;
EXECUTE migracao_email_ativo;
DEALLOCATE PREPARE migracao_email_ativo;
