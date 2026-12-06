package school.sptech.projeto_amar.service;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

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
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

@Service
public class UsuarioService {
  private static final String INDICE_EMAIL_ATIVO = "uk_usuario_email_ativo";

  private final UsuarioRepository repository;
  private final PasswordEncoder passwordEncoder;
  private final GerenciadorTokenJwt gerenciadorTokenJwt;
  private final AuthenticationManager authenticationManager;
  private final TokenRecuperacaoSenhaRepository tokenRecuperacaoSenhaRepository;
  private final EmailService emailService;
  private final String urlRedefinicaoSenha;
  private final SecureRandom secureRandom = new SecureRandom();

  public UsuarioService(UsuarioRepository repository,
      PasswordEncoder passwordEncoder,
      GerenciadorTokenJwt gerenciadorTokenJwt,
      AuthenticationManager authenticationManager,
      TokenRecuperacaoSenhaRepository tokenRecuperacaoSenhaRepository,
      EmailService emailService,
      @org.springframework.beans.factory.annotation.Value("${app.recuperacao-senha.url}") String urlRedefinicaoSenha) {
    this.repository = repository;
    this.passwordEncoder = passwordEncoder;
    this.gerenciadorTokenJwt = gerenciadorTokenJwt;
    this.authenticationManager = authenticationManager;
    this.tokenRecuperacaoSenhaRepository = tokenRecuperacaoSenhaRepository;
    this.emailService = emailService;
    this.urlRedefinicaoSenha = urlRedefinicaoSenha;
  }

  public Usuario cadastrar(Usuario u) {
    if (repository.existsByEmailAndStatus(u.getEmail(), "ATIVO")) {
      throw new EmailJaCadastradoException();
    }

    String senhaHashed = passwordEncoder.encode(u.getSenha());
    u.setSenha(senhaHashed);
    u.setStatus("ATIVO");

    return salvarComEmailUnico(u);
  }

  public UsuarioTokenDTO login(String email, String senha) {
    UsernamePasswordAuthenticationToken credenciais = new UsernamePasswordAuthenticationToken(email, senha);

    Authentication auth = authenticationManager.authenticate(credenciais);
    if (!(auth.getPrincipal() instanceof UsuarioDetalhesDTO usuario)) {
      throw new BadCredentialsException("Credenciais inválidas");
    }

    String token = gerenciadorTokenJwt.generateToken(auth);
    return new UsuarioTokenDTO(usuario.getId(), usuario.getNome(), usuario.getUsername(),
        usuario.getTipoUsuario(), token);
  }

  @Transactional
  public void solicitarRecuperacaoSenha(String email) {
    Usuario usuario = repository.findForUpdateByEmailAndStatus(email, "ATIVO").orElse(null);
    if (usuario == null) {
      return;
    }

    String token = gerarToken();
    tokenRecuperacaoSenhaRepository.deleteByUsuarioId(usuario.getId());

    TokenRecuperacaoSenha tokenRecuperacao = new TokenRecuperacaoSenha();
    tokenRecuperacao.setUsuario(usuario);
    tokenRecuperacao.setTokenHash(gerarHash(token));
    tokenRecuperacao.setExpiraEm(LocalDateTime.now().plusMinutes(15));
    tokenRecuperacao.setUtilizado(false);
    tokenRecuperacaoSenhaRepository.save(tokenRecuperacao);

    String link = UriComponentsBuilder.fromUriString(urlRedefinicaoSenha)
        .queryParam("token", token)
        .build()
        .toUriString();
    emailService.enviarRecuperacaoSenha(usuario.getEmail(), usuario.getNome(), link);
  }

  @Transactional
  public void redefinirSenha(String token, String novaSenha) {
    String hash = gerarHash(token);
    // Bloqueie a conta antes de conferir o token, na mesma ordem da edição e da exclusão.
    Usuario usuario = tokenRecuperacaoSenhaRepository.findUsuarioIdByTokenHash(hash)
        .flatMap(repository::findForUpdateById)
        .filter(u -> "ATIVO".equals(u.getStatus()))
        .orElseThrow(() -> new IllegalArgumentException("Token de recuperação inválido ou expirado"));

    TokenRecuperacaoSenha tokenRecuperacao = tokenRecuperacaoSenhaRepository
        .findByTokenHashAndExpiraEmAfterAndUtilizadoFalse(hash, LocalDateTime.now())
        .orElseThrow(() -> new IllegalArgumentException("Token de recuperação inválido ou expirado"));

    usuario.setSenha(passwordEncoder.encode(novaSenha));
    invalidarTokens(usuario);
    tokenRecuperacao.setUtilizado(true);
    repository.save(usuario);
    tokenRecuperacaoSenhaRepository.save(tokenRecuperacao);
  }

  @Transactional
  public void alterarSenha(Integer usuarioId, String senhaAtual, String novaSenha) {
    Usuario usuario = repository.findForUpdateById(usuarioId).orElseThrow(UsuarioNaoEncontradoException::new);
    if (!"ATIVO".equals(usuario.getStatus()) || !passwordEncoder.matches(senhaAtual, usuario.getSenha())) {
      throw new IllegalArgumentException("Senha atual incorreta");
    }

    usuario.setSenha(passwordEncoder.encode(novaSenha));
    invalidarTokens(usuario);
    tokenRecuperacaoSenhaRepository.deleteByUsuarioId(usuarioId);
    repository.save(usuario);
  }

  public List<Usuario> listarTodos() {
    List<Usuario> usuarios = repository.findAllByStatus("ATIVO");
    if (usuarios.isEmpty()) {
      throw new SemUsuariosCadastradosException();
    }

    return usuarios;
  }

  public List<Usuario> listarPorTipo(String tipoUsuario) {
    if (!Objects.equals(tipoUsuario, TipoUsuario.ADMINISTRADOR.toString())
        && !Objects.equals(tipoUsuario, TipoUsuario.VOLUNTARIO.toString())) {
      throw new TipoInvalidoException();
    }

    TipoUsuario tipo = TipoUsuario.valueOf(tipoUsuario);
    List<Usuario> usuarios = repository.findAllByTipoUsuarioAndStatus(tipo, "ATIVO");

    if (usuarios.isEmpty()) {
      throw new UsuarioNaoEncontradoException();
    }

    return usuarios;
  }

  @Transactional
  public Usuario atualizar(Integer id, Usuario u) {
    Usuario usuarioExistente = repository.findForUpdateById(id)
        .filter(usuario -> "ATIVO".equals(usuario.getStatus()))
        .orElseThrow(UsuarioNaoEncontradoException::new);
    if (repository.existsByEmailAndStatusAndIdNot(u.getEmail(), "ATIVO", id)) {
      throw new EmailJaCadastradoException();
    }

    if (!Objects.equals(usuarioExistente.getEmail(), u.getEmail())) {
      tokenRecuperacaoSenhaRepository.deleteByUsuarioId(id);
    }
    usuarioExistente.setNome(u.getNome());
    usuarioExistente.setEmail(u.getEmail());
    invalidarTokens(usuarioExistente);

    return salvarComEmailUnico(usuarioExistente);
  }

  @Transactional
  public void remover(Integer id) {
    Usuario usuario = repository.findForUpdateById(id).orElseThrow(UsuarioNaoEncontradoException::new);
    if ("INATIVO".equals(usuario.getStatus())) {
      return;
    }

    if (usuario.getTipoUsuario().equals(TipoUsuario.ADMINISTRADOR)) {
      List<Usuario> administradores = repository.findAllByTipoUsuarioAndStatus(TipoUsuario.ADMINISTRADOR, "ATIVO");
      if (administradores.size() <= 1) {
        throw new ExcluirAdminException();
      }
    }
    usuario.setStatus("INATIVO");
    invalidarTokens(usuario);
    tokenRecuperacaoSenhaRepository.deleteByUsuarioId(id);
    repository.save(usuario);
  }

  private Usuario salvarComEmailUnico(Usuario usuario) {
    try {
      return repository.saveAndFlush(usuario);
    } catch (DataIntegrityViolationException exception) {
      if (exception.getCause() instanceof ConstraintViolationException violacao) {
        String restricao = violacao.getConstraintName();
        if (INDICE_EMAIL_ATIVO.equals(restricao)
            || ("usuario." + INDICE_EMAIL_ATIVO).equals(restricao)) {
          throw new EmailJaCadastradoException();
        }
      }
      throw exception;
    }
  }

  private String gerarToken() {
    byte[] bytes = new byte[32];
    secureRandom.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private String gerarHash(String valor) {
    try {
      byte[] hash = MessageDigest.getInstance("SHA-256")
          .digest(valor.getBytes(StandardCharsets.UTF_8));
      return java.util.HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 não está disponível", e);
    }
  }

  @Transactional
  public void invalidarTokens(Integer id) {
    Usuario usuario = repository.findForUpdateById(id).orElseThrow(UsuarioNaoEncontradoException::new);
    invalidarTokens(usuario);
    repository.save(usuario);
  }

  private void invalidarTokens(Usuario usuario) {
    usuario.setVersaoToken(usuario.getVersaoToken() + 1);
  }

}
