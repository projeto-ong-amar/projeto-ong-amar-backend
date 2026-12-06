package school.sptech.projeto_amar;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import school.sptech.projeto_amar.config.GerenciadorTokenJwt;
import school.sptech.projeto_amar.domain.TokenRecuperacaoSenha;
import school.sptech.projeto_amar.domain.Usuario;
import school.sptech.projeto_amar.domain.enums.TipoUsuario;
import school.sptech.projeto_amar.dto.usuario.UsuarioDetalhesDTO;
import school.sptech.projeto_amar.repository.TokenRecuperacaoSenhaRepository;
import school.sptech.projeto_amar.repository.UsuarioRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.HexFormat;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key")
@AutoConfigureMockMvc
class ReusoEmailIntegrationTest {
    @Autowired private MockMvc mvc;
    @Autowired private UsuarioRepository usuarios;
    @Autowired private TokenRecuperacaoSenhaRepository tokensRecuperacao;
    @Autowired private PasswordEncoder encoder;
    @Autowired private GerenciadorTokenJwt jwt;
    @Value("${jwt.secret}") private String segredoJwt;

    private Cookie adminCookie;
    private Cookie csrf;

    @BeforeEach
    void prepararSessaoAdmin() throws Exception {
        adminCookie = autenticar(criarUsuario(TipoUsuario.ADMINISTRADOR));
        csrf = mvc.perform(get("/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(csrf);
    }

    @Test
    void editaComEmailLiberadoSemTransferirSessaoOuRecuperacao() throws Exception {
        Usuario excluido = criarUsuario(TipoUsuario.VOLUNTARIO);
        Usuario destinatario = criarUsuario(TipoUsuario.VOLUNTARIO);
        Cookie sessaoExcluido = autenticar(excluido);
        String linkExcluido = criarTokenRecuperacao(excluido);
        String linkDestinatario = criarTokenRecuperacao(destinatario);

        mvc.perform(delete("/usuarios/{id}", excluido.getId())
                .cookie(adminCookie, csrf).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent());
        mvc.perform(put("/usuarios/{id}", destinatario.getId())
                .cookie(adminCookie, csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(dadosUsuario(excluido.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(destinatario.getId()))
                .andExpect(jsonPath("$.email").value(excluido.getEmail()));

        Usuario antigo = usuarios.findById(excluido.getId()).orElseThrow();
        assertEquals("INATIVO", antigo.getStatus());
        assertEquals(excluido.getEmail(), antigo.getEmail());
        redefinirSenha(linkExcluido, 400);
        redefinirSenha(linkDestinatario, 400);
        mvc.perform(get("/usuarios/me").cookie(sessaoExcluido)).andExpect(status().isUnauthorized());
        mvc.perform(get("/usuarios/me").cookie(tokenLegado(excluido.getEmail(), 1)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/usuarios/login").contentType(MediaType.APPLICATION_JSON)
                .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .content("""
                        {"email":"%s","senha":"Senha@123"}
                        """.formatted(excluido.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(destinatario.getId()));
        redefinirSenha(criarTokenRecuperacao(usuarios.findById(destinatario.getId()).orElseThrow()), 204);
    }

    @Test
    void cadastraComEmailLiberadoERejeitaReusoEnquantoContaEstiverAtiva() throws Exception {
        Usuario excluido = criarUsuario(TipoUsuario.VOLUNTARIO);
        Usuario outro = criarUsuario(TipoUsuario.VOLUNTARIO);
        mvc.perform(delete("/usuarios/{id}", excluido.getId())
                .cookie(adminCookie, csrf).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent());

        String cadastro = """
                {"nome":"Novo usuário","email":"%s","senha":"Senha@123","tipoUsuario":"VOLUNTARIO","status":"ATIVO"}
                """.formatted(excluido.getEmail());
        mvc.perform(post("/usuarios/cadastrar").cookie(adminCookie, csrf)
                .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON).content(cadastro))
                .andExpect(status().isCreated());
        mvc.perform(put("/usuarios/{id}", outro.getId())
                .cookie(adminCookie, csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(dadosUsuario(excluido.getEmail())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Este e-mail já está em uso por outra conta ativa."));
        mvc.perform(put("/usuarios/{id}", outro.getId())
                .cookie(adminCookie, csrf).header("X-XSRF-TOKEN", csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(dadosUsuario(outro.getEmail())))
                .andExpect(status().isOk());
    }

    private Usuario criarUsuario(TipoUsuario tipo) {
        Usuario usuario = new Usuario();
        usuario.setNome("Usuário de teste");
        usuario.setEmail(UUID.randomUUID() + "@example.com");
        usuario.setSenha(encoder.encode("Senha@123"));
        usuario.setTipoUsuario(tipo);
        usuario.setStatus("ATIVO");
        return usuarios.save(usuario);
    }

    private Cookie autenticar(Usuario usuario) {
        var detalhes = new UsuarioDetalhesDTO(usuario);
        return new Cookie("authToken", jwt.generateToken(
                new UsernamePasswordAuthenticationToken(detalhes, null, detalhes.getAuthorities())));
    }

    private Cookie tokenLegado(String email, int versao) {
        String token = Jwts.builder().subject(email).claim("tokenVersion", versao)
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(segredoJwt))).compact();
        return new Cookie("authToken", token);
    }

    private String criarTokenRecuperacao(Usuario usuario) throws Exception {
        String valor = UUID.randomUUID().toString();
        var token = new TokenRecuperacaoSenha();
        token.setUsuario(usuario);
        token.setTokenHash(hash(valor));
        token.setExpiraEm(LocalDateTime.now().plusMinutes(15));
        tokensRecuperacao.save(token);
        return valor;
    }

    private void redefinirSenha(String token, int statusEsperado) throws Exception {
        mvc.perform(post("/usuarios/redefinir-senha").cookie(csrf)
                .header("X-XSRF-TOKEN", csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token":"%s","novaSenha":"NovaSenha@123"}
                        """.formatted(token)))
                .andExpect(status().is(statusEsperado));
    }

    private static String hash(String valor) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(valor.getBytes(StandardCharsets.UTF_8)));
    }

    private String dadosUsuario(String email) {
        return """
                {"nome":"Nome editado","email":"%s","tipoUsuario":"VOLUNTARIO","status":"ATIVO"}
                """.formatted(email);
    }
}
