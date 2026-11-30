package school.sptech.projeto_amar;

import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import school.sptech.projeto_amar.domain.Usuario;
import school.sptech.projeto_amar.domain.enums.TipoUsuario;

import java.sql.DriverManager;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class UsuarioSchemaMigrationTest {
    @Test
    void atualizarBancoLegadoPreservaUsuariosEPreencheDataApenasNosNovos() throws Exception {
        // Permite repetir a mesma regressão em MySQL descartável, sem usar o banco da aplicação.
        String url = System.getProperty("test.usuario.jdbc.url",
                "jdbc:h2:mem:usuario_migracao;MODE=MySQL;DB_CLOSE_DELAY=-1");
        String usuarioBanco = System.getProperty("test.usuario.jdbc.user", "sa");
        String senhaBanco = System.getProperty("test.usuario.jdbc.password", "");
        try (var connection = DriverManager.getConnection(url, usuarioBanco, senhaBanco);
             var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE usuario (
                        id INT PRIMARY KEY AUTO_INCREMENT,
                        nome VARCHAR(255), email VARCHAR(255), senha VARCHAR(255),
                        tipo_usuario VARCHAR(30), status VARCHAR(45), versao_token INT NOT NULL
                    )
                    """);
            statement.execute("""
                    INSERT INTO usuario (id, nome, email, senha, tipo_usuario, status, versao_token)
                    VALUES (1, 'Legado', 'legado@example.com', 'hash-fixture',
                            'ADMINISTRADOR', 'ATIVO', 0)
                    """);
        }

        java.util.function.Supplier<Configuration> configuration = () -> new Configuration()
                .addAnnotatedClass(Usuario.class)
                .setPhysicalNamingStrategy(new org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl())
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.username", usuarioBanco)
                .setProperty("hibernate.connection.password", senhaBanco)
                .setProperty("hibernate.hbm2ddl.auto", "update")
                .setProperty("hibernate.hbm2ddl.halt_on_error", "true");
        Integer novoId;
        LocalDateTime dataCadastro;
        try (var factory = configuration.get().buildSessionFactory();
             var session = factory.openSession()) {
            var transaction = session.beginTransaction();
            Usuario legado = session.find(Usuario.class, 1);
            assertEquals("Legado", legado.getNome());
            assertEquals("hash-fixture", legado.getSenha());
            assertNull(legado.getDataCadastro(), "Não inventar data histórica");
            legado.setNome("Legado editado");

            Usuario novo = new Usuario();
            novo.setNome("Novo");
            novo.setEmail("novo@example.com");
            novo.setSenha("hash-fixture");
            novo.setTipoUsuario(TipoUsuario.VOLUNTARIO);
            novo.setStatus("ATIVO");
            LocalDateTime antes = LocalDateTime.now();
            session.persist(novo);
            assertNotNull(novo.getDataCadastro());
            assertFalse(novo.getDataCadastro().isBefore(antes));
            assertFalse(novo.getDataCadastro().isAfter(LocalDateTime.now()));
            transaction.commit();
            novoId = novo.getId();
            session.clear();
            dataCadastro = session.find(Usuario.class, novoId).getDataCadastro();

            transaction = session.beginTransaction();
            session.find(Usuario.class, novoId).setNome("Novo editado");
            transaction.commit();
        }

        // Uma segunda inicialização não pode reescrever datas nem quebrar usuários antigos.
        try (var factory = configuration.get().buildSessionFactory();
             var session = factory.openSession()) {
            Usuario legado = session.find(Usuario.class, 1);
            assertEquals("Legado editado", legado.getNome());
            assertNull(legado.getDataCadastro());
            Usuario novo = session.find(Usuario.class, novoId);
            assertEquals("Novo editado", novo.getNome());
            assertEquals(dataCadastro, novo.getDataCadastro());
        }
    }
}
