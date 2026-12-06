package school.sptech.projeto_amar.service;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import school.sptech.projeto_amar.config.GerenciadorTokenJwt;
import school.sptech.projeto_amar.domain.TokenRecuperacaoSenha;
import school.sptech.projeto_amar.domain.Usuario;
import school.sptech.projeto_amar.domain.enums.TipoUsuario;
import school.sptech.projeto_amar.dto.usuario.UsuarioDetalhesDTO;
import school.sptech.projeto_amar.dto.usuario.UsuarioTokenDTO;
import school.sptech.projeto_amar.exception.usuarioExceptions.*;
import school.sptech.projeto_amar.repository.TokenRecuperacaoSenhaRepository;
import school.sptech.projeto_amar.repository.UsuarioRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UsuarioServiceTest {

    @InjectMocks
    private UsuarioService service;

    @Mock
    private UsuarioRepository repository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private GerenciadorTokenJwt gerenciadorTokenJwt;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private TokenRecuperacaoSenhaRepository tokenRecuperacaoSenhaRepository;

    @Mock
    private EmailService emailService;

    private Usuario usuario;

    @BeforeEach
    void setUp() {
        usuario = new Usuario();
        usuario.setId(1);
        usuario.setNome("João Silva");
        usuario.setEmail("joao@email.com");
        usuario.setSenha("Senha@123");
        usuario.setTipoUsuario(TipoUsuario.VOLUNTARIO);
        usuario.setStatus("ATIVO");
    }

    @Nested
    @DisplayName("cadastrar()")
    class Cadastrar {

        @Test
        @DisplayName("Deve cadastrar usuário com dados válidos")
        void deveCadastrarComSucesso() {
            when(passwordEncoder.encode(anyString())).thenReturn("senhaHasheada");
            when(repository.saveAndFlush(any(Usuario.class))).thenReturn(usuario);

            Usuario resultado = service.cadastrar(usuario);

            assertNotNull(resultado);
            assertEquals("ATIVO", resultado.getStatus());
            verify(repository).saveAndFlush(any(Usuario.class));
        }

        @Test
        @DisplayName("Deve lançar exceção quando email já cadastrado")
        void deveLancarExcecaoEmailDuplicado() {
            when(repository.existsByEmailAndStatus(usuario.getEmail(), "ATIVO")).thenReturn(true);

            assertThrows(EmailJaCadastradoException.class, () -> service.cadastrar(usuario));
            verify(repository, never()).saveAndFlush(any());
        }

        @Test
        void deveTraduzirColisaoNoIndiceDeEmailAtivoAposValidacao() {
            var violacao = new ConstraintViolationException("Chave duplicada",
                    new SQLException("Chave duplicada", "23000", 1062), "usuario.uk_usuario_email_ativo");
            when(passwordEncoder.encode(anyString())).thenReturn("senhaHasheada");
            when(repository.saveAndFlush(usuario)).thenThrow(new DataIntegrityViolationException("Conflito", violacao));

            assertThrows(EmailJaCadastradoException.class, () -> service.cadastrar(usuario));
        }
    }

    @Nested
    @DisplayName("login()")
    class Login {

        @Test
        @DisplayName("Deve retornar token com credenciais válidas")
        void deveRetornarTokenComSucesso() {
            Authentication auth = mock(Authentication.class);
            when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                    .thenReturn(auth);
            when(auth.getPrincipal()).thenReturn(new UsuarioDetalhesDTO(usuario));
            when(gerenciadorTokenJwt.generateToken(auth)).thenReturn("token-jwt");

            UsuarioTokenDTO resultado = service.login("joao@email.com", "Senha@123");

            assertNotNull(resultado);
            assertEquals("token-jwt", resultado.token());
            assertEquals("joao@email.com", resultado.email());
        }

        @Test
        @DisplayName("Deve lançar exceção com credenciais inválidas")
        void deveLancarExcecaoCredenciaisInvalidas() {
            when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                    .thenThrow(new BadCredentialsException("Credenciais inválidas"));

            assertThrows(BadCredentialsException.class,
                    () -> service.login("joao@email.com", "senhaErrada"));
        }

        @Test
        @DisplayName("Deve retornar falha genérica quando não há usuário autenticado")
        void deveRejeitarPrincipalInvalido() {
            Authentication auth = mock(Authentication.class);
            when(authenticationManager.authenticate(any())).thenReturn(auth);

            assertThrows(BadCredentialsException.class,
                    () -> service.login("joao@email.com", "Senha@123"));
        }
    }

    @Nested
    @DisplayName("recuperação de senha")
    class RecuperacaoSenha {

        @Test
        @DisplayName("Deve gerar token de uso único e enviar e-mail para usuário ativo")
        void deveSolicitarRecuperacaoParaUsuarioAtivo() {
            when(repository.findForUpdateByEmailAndStatus("joao@email.com", "ATIVO"))
                    .thenReturn(Optional.of(usuario));

            UsuarioService serviceComUrl = criarServiceComUrl();
            serviceComUrl.solicitarRecuperacaoSenha("joao@email.com");

            var tokenCaptor = org.mockito.ArgumentCaptor.forClass(TokenRecuperacaoSenha.class);
            var linkCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
            verify(tokenRecuperacaoSenhaRepository).deleteByUsuarioId(1);
            verify(tokenRecuperacaoSenhaRepository).save(tokenCaptor.capture());
            verify(emailService).enviarRecuperacaoSenha(
                    eq("joao@email.com"), eq("João Silva"), linkCaptor.capture());

            TokenRecuperacaoSenha token = tokenCaptor.getValue();
            assertEquals(usuario, token.getUsuario());
            assertFalse(token.isUtilizado());
            assertEquals(64, token.getTokenHash().length());
            assertTrue(token.getExpiraEm().isAfter(LocalDateTime.now().plusMinutes(14)));
            assertTrue(linkCaptor.getValue().startsWith("http://localhost:5173/redefinir-senha?token="));
        }

        @Test
        @DisplayName("Não deve enviar e-mail para endereço sem conta")
        void naoDeveRevelarEmailInexistente() {
            when(repository.findForUpdateByEmailAndStatus("ausente@email.com", "ATIVO"))
                    .thenReturn(Optional.empty());

            criarServiceComUrl().solicitarRecuperacaoSenha("ausente@email.com");

            verifyNoInteractions(tokenRecuperacaoSenhaRepository, emailService);
        }

        @Test
        @DisplayName("Deve alterar senha e invalidar token válido")
        void deveRedefinirSenhaComTokenValido() throws Exception {
            String tokenPuro = "token-para-teste";
            TokenRecuperacaoSenha token = new TokenRecuperacaoSenha();
            token.setUsuario(usuario);
            token.setTokenHash(gerarHash(tokenPuro));
            token.setExpiraEm(LocalDateTime.now().plusMinutes(15));
            token.setUtilizado(false);
            when(tokenRecuperacaoSenhaRepository.findUsuarioIdByTokenHash(token.getTokenHash()))
                    .thenReturn(Optional.of(usuario.getId()));
            when(repository.findForUpdateById(usuario.getId())).thenReturn(Optional.of(usuario));
            when(tokenRecuperacaoSenhaRepository.findByTokenHashAndExpiraEmAfterAndUtilizadoFalse(
                    eq(gerarHash(tokenPuro)), any(LocalDateTime.class))).thenReturn(Optional.of(token));
            when(passwordEncoder.encode("NovaSenha@1")).thenReturn("novaSenhaHash");

            criarServiceComUrl().redefinirSenha(tokenPuro, "NovaSenha@1");

            assertEquals("novaSenhaHash", usuario.getSenha());
            assertTrue(token.isUtilizado());
            verify(repository).save(usuario);
            verify(tokenRecuperacaoSenhaRepository).save(token);
        }

        @Test
        @DisplayName("Deve rejeitar token inexistente ou expirado")
        void deveRejeitarTokenInvalido() {
            when(tokenRecuperacaoSenhaRepository.findUsuarioIdByTokenHash(anyString())).thenReturn(Optional.empty());

            assertThrows(IllegalArgumentException.class,
                    () -> criarServiceComUrl().redefinirSenha("token-invalido", "NovaSenha@1"));
            verify(repository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("listarTodos()")
    class ListarTodos {

        @Test
        @DisplayName("Deve retornar lista de usuários ativos")
        void deveRetornarLista() {
            when(repository.findAllByStatus("ATIVO")).thenReturn(List.of(usuario));

            List<Usuario> resultado = service.listarTodos();

            assertFalse(resultado.isEmpty());
            assertEquals(1, resultado.size());
        }

        @Test
        @DisplayName("Deve lançar exceção quando não há usuários ativos")
        void deveLancarExcecaoSemUsuarios() {
            when(repository.findAllByStatus("ATIVO")).thenReturn(Collections.emptyList());

            assertThrows(SemUsuariosCadastradosException.class, () -> service.listarTodos());
        }
    }

    @Nested
    @DisplayName("listarPorTipo()")
    class ListarPorTipo {

        @Test
        @DisplayName("Deve retornar lista filtrada por ADMINISTRADOR")
        void deveRetornarListaAdmin() {
            usuario.setTipoUsuario(TipoUsuario.ADMINISTRADOR);
            when(repository.findAllByTipoUsuarioAndStatus(TipoUsuario.ADMINISTRADOR, "ATIVO"))
                    .thenReturn(List.of(usuario));

            List<Usuario> resultado = service.listarPorTipo("ADMINISTRADOR");

            assertFalse(resultado.isEmpty());
        }

        @Test
        @DisplayName("Deve retornar lista filtrada por VOLUNTARIO")
        void deveRetornarListaVoluntario() {
            when(repository.findAllByTipoUsuarioAndStatus(TipoUsuario.VOLUNTARIO, "ATIVO"))
                    .thenReturn(List.of(usuario));

            List<Usuario> resultado = service.listarPorTipo("VOLUNTARIO");

            assertFalse(resultado.isEmpty());
        }

        @Test
        @DisplayName("Deve lançar exceção para tipo inválido")
        void deveLancarExcecaoTipoInvalido() {
            assertThrows(TipoInvalidoException.class, () -> service.listarPorTipo("INVALIDO"));
        }

        @Test
        @DisplayName("Deve lançar exceção quando tipo válido sem resultados")
        void deveLancarExcecaoSemResultados() {
            when(repository.findAllByTipoUsuarioAndStatus(TipoUsuario.VOLUNTARIO, "ATIVO"))
                    .thenReturn(Collections.emptyList());

            assertThrows(UsuarioNaoEncontradoException.class,
                    () -> service.listarPorTipo("VOLUNTARIO"));
        }
    }

    @Nested
    @DisplayName("atualizar()")
    class Atualizar {

        @Test
        @DisplayName("Deve atualizar usuário com ID existente")
        void deveAtualizarComSucesso() {
            when(repository.findForUpdateById(1)).thenReturn(Optional.of(usuario));
            when(repository.saveAndFlush(any(Usuario.class))).thenReturn(usuario);

            Usuario novosDados = new Usuario();
            novosDados.setNome("Novo Nome");
            novosDados.setEmail("novo@email.com");
            novosDados.setSenha("NovaSenha@1");

            Usuario resultado = service.atualizar(1, novosDados);

            assertNotNull(resultado);
            verify(repository).saveAndFlush(any(Usuario.class));
            verify(tokenRecuperacaoSenhaRepository).deleteByUsuarioId(1);
            assertEquals(1, usuario.getVersaoToken());
            assertEquals("Senha@123", usuario.getSenha());
            verifyNoInteractions(passwordEncoder);
        }

        @Test
        @DisplayName("Deve lançar exceção para ID inexistente")
        void deveLancarExcecaoIdInexistente() {
            when(repository.findForUpdateById(99)).thenReturn(Optional.empty());

            Usuario novosDados = new Usuario();
            assertThrows(UsuarioNaoEncontradoException.class,
                    () -> service.atualizar(99, novosDados));
        }
    }

    @Nested
    @DisplayName("alterarSenha()")
    class AlterarSenha {
        @Test
        void deveValidarSenhaAtualSalvarHashEInvalidarSessoes() {
            when(repository.findForUpdateById(1)).thenReturn(Optional.of(usuario));
            when(passwordEncoder.matches("Senha@123", usuario.getSenha())).thenReturn(true);
            when(passwordEncoder.encode("NovaSenha@1")).thenReturn("novoHash");

            service.alterarSenha(1, "Senha@123", "NovaSenha@1");

            assertEquals("novoHash", usuario.getSenha());
            assertEquals(1, usuario.getVersaoToken());
            verify(repository).save(usuario);
            verify(tokenRecuperacaoSenhaRepository).deleteByUsuarioId(1);
        }

        @Test
        void naoDeveAlterarSenhaQuandoAtualIncorreta() {
            when(repository.findForUpdateById(1)).thenReturn(Optional.of(usuario));

            assertThrows(IllegalArgumentException.class,
                    () -> service.alterarSenha(1, "incorreta", "NovaSenha@1"));

            assertEquals("Senha@123", usuario.getSenha());
            assertEquals(0, usuario.getVersaoToken());
            verify(passwordEncoder, never()).encode(anyString());
            verify(repository, never()).save(any());
            verifyNoInteractions(tokenRecuperacaoSenhaRepository);
        }

        @Test
        void deveRejeitarUsuarioInativo() {
            usuario.setStatus("INATIVO");
            when(repository.findForUpdateById(1)).thenReturn(Optional.of(usuario));

            assertThrows(IllegalArgumentException.class,
                    () -> service.alterarSenha(1, "Senha@123", "NovaSenha@1"));
            verifyNoInteractions(passwordEncoder, tokenRecuperacaoSenhaRepository);
            verify(repository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("remover()")
    class Remover {

        @Test
        @DisplayName("Deve inativar usuário VOLUNTARIO existente")
        void deveInativarVoluntario() {
            usuario.setTipoUsuario(TipoUsuario.VOLUNTARIO);
            when(repository.findForUpdateById(1)).thenReturn(Optional.of(usuario));
            when(repository.save(any(Usuario.class))).thenReturn(usuario);

            service.remover(1);

            verify(repository).save(argThat(u -> "INATIVO".equals(u.getStatus())));
            assertEquals(1, usuario.getVersaoToken());
        }

        @Test
        @DisplayName("Deve invalidar tokens ao encerrar sessão")
        void deveInvalidarTokensAoEncerrarSessao() {
            when(repository.findForUpdateById(1)).thenReturn(Optional.of(usuario));

            service.invalidarTokens(1);

            assertEquals(1, usuario.getVersaoToken());
            verify(repository).save(usuario);
        }

        @Test
        @DisplayName("Deve lançar exceção para ID inexistente")
        void deveLancarExcecaoIdInexistente() {
            when(repository.findForUpdateById(99)).thenReturn(Optional.empty());

            assertThrows(UsuarioNaoEncontradoException.class, () -> service.remover(99));
        }

        @Test
        @DisplayName("Deve lançar exceção ao remover último ADMINISTRADOR")
        void deveLancarExcecaoUltimoAdmin() {
            usuario.setTipoUsuario(TipoUsuario.ADMINISTRADOR);
            when(repository.findForUpdateById(1)).thenReturn(Optional.of(usuario));
            when(repository.findAllByTipoUsuarioAndStatus(TipoUsuario.ADMINISTRADOR, "ATIVO"))
                    .thenReturn(List.of(usuario));

            assertThrows(ExcluirAdminException.class, () -> service.remover(1));
        }

        @Test
        @DisplayName("Deve inativar ADMINISTRADOR quando existem outros admins")
        void deveInativarAdminQuandoExistemOutros() {
            usuario.setTipoUsuario(TipoUsuario.ADMINISTRADOR);
            Usuario outroAdmin = new Usuario();
            outroAdmin.setId(2);
            outroAdmin.setTipoUsuario(TipoUsuario.ADMINISTRADOR);

            when(repository.findForUpdateById(1)).thenReturn(Optional.of(usuario));
            when(repository.findAllByTipoUsuarioAndStatus(TipoUsuario.ADMINISTRADOR, "ATIVO"))
                    .thenReturn(List.of(usuario, outroAdmin));
            when(repository.save(any(Usuario.class))).thenReturn(usuario);

            service.remover(1);

            verify(repository).save(argThat(u -> "INATIVO".equals(u.getStatus())));
        }
    }

    private UsuarioService criarServiceComUrl() {
        return new UsuarioService(repository, passwordEncoder, gerenciadorTokenJwt,
                authenticationManager, tokenRecuperacaoSenhaRepository, emailService,
                "http://localhost:5173/redefinir-senha");
    }

    private String gerarHash(String valor) throws Exception {
        return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(valor.getBytes(StandardCharsets.UTF_8)));
    }
}
