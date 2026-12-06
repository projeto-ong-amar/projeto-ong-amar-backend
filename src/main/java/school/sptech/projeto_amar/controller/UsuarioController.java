package school.sptech.projeto_amar.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import school.sptech.projeto_amar.domain.Usuario;
import school.sptech.projeto_amar.dto.usuario.*;
import school.sptech.projeto_amar.mapper.UsuarioMapping;
import school.sptech.projeto_amar.service.UsuarioService;
import school.sptech.projeto_amar.service.LoginAttemptService;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/usuarios")
@Tag(name = "Usuários", description = "Endpoints para gerenciamento de usuários")
public class UsuarioController {

        private final UsuarioService service;
        private final LoginAttemptService loginAttemptService;

        @Value("${security.cookie.max-age-seconds}")
        private Long cookieMaxAge;
        @Value("${security.cookie.secure}")
        private boolean secureCookie;

        public static final String COOKIE_NOME = "authToken";

        public UsuarioController(UsuarioService service, LoginAttemptService loginAttemptService) {
                this.service = service;
                this.loginAttemptService = loginAttemptService;
        }

        @PostMapping("/cadastrar")
        @Operation(summary = "Cadastrar usuário", description = "Cria um novo usuário no sistema. Requer perfil ADMINISTRADOR")
        @ApiResponses({
                        @ApiResponse(responseCode = "201", description = "Usuário cadastrado com sucesso"),
                        @ApiResponse(responseCode = "400", description = "Dados inválidos"),
                        @ApiResponse(responseCode = "403", description = "Acesso negado"),
                        @ApiResponse(responseCode = "409", description = "E-mail em uso por outra conta ativa")
        })
        @PreAuthorize("hasRole('ADMINISTRADOR')")
        public ResponseEntity<UsuarioResponseDTO> cadastrar(@Valid @RequestBody UsuarioRequestDTO u) {
                Usuario cadastrado = service.cadastrar(UsuarioMapping.toDomain(u));
                return ResponseEntity.status(201).body(UsuarioMapping.toResponse(cadastrado));
        }

        @PostMapping("/login")
        @Operation(summary = "Login", description = "Autentica o usuário e retorna um token via cookie HttpOnly")
        @ApiResponses({
                        @ApiResponse(responseCode = "200", description = "Login realizado com sucesso", headers = @Header(name = "Set-Cookie", description = "authToken (HttpOnly, SameSite=Strict)", schema = @Schema(type = "string", example = "authToken=eyJhbGc...; Path=/; HttpOnly; SameSite=Strict"))),
                        @ApiResponse(responseCode = "400", description = "Dados inválidos"),
                        @ApiResponse(responseCode = "401", description = "Credenciais inválidas")
        })
        public ResponseEntity<?> login(
                        @Valid @RequestBody UsuarioLoginDTO loginDTO,
                        HttpServletResponse response,
                        HttpServletRequest request) {
                String ip = request.getRemoteAddr();

                try {
                        loginAttemptService.verificarPermitido(ip, loginDTO.email());
                        UsuarioTokenDTO tokenDTO = service.login(loginDTO.email(), loginDTO.senha());

                        ResponseCookie cookie = ResponseCookie.from(COOKIE_NOME, tokenDTO.token())
                                        .httpOnly(true)
                                        .secure(secureCookie)
                                        .sameSite("Strict")
                                        .path("/")
                                        .maxAge(Duration.ofSeconds(cookieMaxAge))
                                        .build();

                        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
                        loginAttemptService.limpar(ip, loginDTO.email());

                        return ResponseEntity
                                        .ok(new UsuarioSessaoDTO(tokenDTO.userId(), tokenDTO.nome(), tokenDTO.email(),
                                                        tokenDTO.tipoUsuario()));
                } catch (AuthenticationException exception) {
                        loginAttemptService.registrarFalha(ip, loginDTO.email());
                        return ResponseEntity.status(401).body(Map.of("mensagem", "Credenciais inválidas"));
                }
        }

        @PostMapping("/recuperacao-senha")
        @Operation(summary = "Solicitar recuperação de senha", description = "Solicita o envio de um link de redefinição para o e-mail informado. "
                        + "Por segurança, a resposta não informa se existe uma conta ativa para esse endereço. "
                        + "O link enviado expira em 15 minutos.")
        @ApiResponses({
                        @ApiResponse(responseCode = "204", description = "Solicitação processada; se houver uma conta ativa, um link será enviado"),
                        @ApiResponse(responseCode = "400", description = "E-mail ausente ou em formato inválido"),
                        @ApiResponse(responseCode = "403", description = "Token CSRF ausente ou inválido")
        })
        public ResponseEntity<Void> solicitarRecuperacaoSenha(
                        @Valid @RequestBody RecuperacaoSenhaRequestDTO requestDTO) {
                service.solicitarRecuperacaoSenha(requestDTO.email());
                return ResponseEntity.noContent().build();
        }

        @PostMapping("/redefinir-senha")
        @Operation(summary = "Redefinir senha", description = "Define uma nova senha usando o token recebido por e-mail. "
                        + "O token precisa estar válido, não expirado nem utilizado. A nova senha deve ter de 8 a 25 caracteres, "
                        + "incluindo letra maiúscula, letra minúscula, número e um caractere especial dentre @$!%*?&.")
        @ApiResponses({
                        @ApiResponse(responseCode = "204", description = "Senha redefinida com sucesso"),
                        @ApiResponse(responseCode = "400", description = "Token inválido/expirado ou dados da nova senha inválidos"),
                        @ApiResponse(responseCode = "403", description = "Token CSRF ausente ou inválido")
        })
        public ResponseEntity<Void> redefinirSenha(
                        @Valid @RequestBody RedefinicaoSenhaRequestDTO requestDTO) {
                try {
                        service.redefinirSenha(requestDTO.token(), requestDTO.novaSenha());
                        return ResponseEntity.noContent().build();
                } catch (IllegalArgumentException exception) {
                        return ResponseEntity.badRequest().build();
                }
        }

        @PatchMapping("/me/senha")
        @Operation(summary = "Alterar a própria senha", description = "Valida a senha atual e altera a senha do usuário autenticado. "
                        + "A nova senha deve ter de 8 a 25 caracteres, incluindo maiúscula, minúscula, número e caractere especial (@$!%*?&). "
                        + "Após o sucesso, todas as sessões são invalidadas e é necessário fazer login novamente.")
        @ApiResponses({
                        @ApiResponse(responseCode = "204", description = "Senha alterada com sucesso"),
                        @ApiResponse(responseCode = "400", description = "Senha atual incorreta ou nova senha inválida"),
                        @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
                        @ApiResponse(responseCode = "403", description = "Token CSRF ausente ou inválido")
        })
        public ResponseEntity<?> alterarSenha(
                        @AuthenticationPrincipal UsuarioDetalhesDTO usuario,
                        @Valid @RequestBody AlteracaoSenhaRequestDTO requestDTO) {
                try {
                        service.alterarSenha(usuario.getId(), requestDTO.senhaAtual(), requestDTO.novaSenha());
                        return ResponseEntity.noContent().build();
                } catch (IllegalArgumentException exception) {
                        return ResponseEntity.badRequest().body(Map.of("mensagem", "Senha atual incorreta"));
                }
        }

        @PostMapping("/logout")
        @Operation(summary = "Logout", description = "Remove o cookie de autenticação do cliente")
        @ApiResponses({
                        @ApiResponse(responseCode = "204", description = "Logout realizado com sucesso"),
                        @ApiResponse(responseCode = "401", description = "Usuário não autenticado")
        })
        public ResponseEntity<Void> logout(HttpServletResponse response,
                        @AuthenticationPrincipal UsuarioDetalhesDTO usuario) {

                service.invalidarTokens(usuario.getId());

                ResponseCookie cookie = ResponseCookie.from(COOKIE_NOME, "")
                                .httpOnly(true)
                                .secure(secureCookie)
                                .sameSite("Strict")
                                .path("/")
                                .maxAge(0)
                                .build();

                response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

                return ResponseEntity.noContent().build();
        }

        @GetMapping("/me")
        @Operation(summary = "Obter usuário autenticado", description = "Retorna o ID, nome e e-mail do usuário associado à sessão autenticada.")
        @ApiResponses({
                        @ApiResponse(responseCode = "200", description = "Dados da sessão retornados com sucesso"),
                        @ApiResponse(responseCode = "401", description = "Usuário não autenticado")
        })
        public ResponseEntity<UsuarioSessaoDTO> me(@AuthenticationPrincipal UsuarioDetalhesDTO usuario) {
                return ResponseEntity.ok(new UsuarioSessaoDTO(
                                usuario.getId(), usuario.getNome(), usuario.getUsername(),
                                usuario.getTipoUsuario()));
        }

        @GetMapping
        @Operation(summary = "Listar usuários", description = "Lista todos os usuários ou filtra por tipo. Requer perfil ADMINISTRADOR")
        @ApiResponses({
                        @ApiResponse(responseCode = "200", description = "Lista retornada com sucesso"),
                        @ApiResponse(responseCode = "403", description = "Acesso negado")
        })
        @PreAuthorize("hasRole('ADMINISTRADOR')")
        public ResponseEntity<List<UsuarioResponseDTO>> listarTodos(
                        @Parameter(description = "Tipo do usuário (ADMINISTRADOR ou VOLUNTARIO)") @RequestParam(required = false) String tipoUsuario) {

                List<UsuarioResponseDTO> usuarios;

                if (tipoUsuario != null) {
                        usuarios = service.listarPorTipo(tipoUsuario.toUpperCase())
                                        .stream().map(UsuarioMapping::toResponse).toList();
                } else {
                        usuarios = service.listarTodos()
                                        .stream().map(UsuarioMapping::toResponse).toList();
                }

                return ResponseEntity.ok(usuarios);
        }

        @PutMapping("/{id}")
        @Operation(summary = "Atualizar usuário", description = "Atualiza os dados de um usuário pelo ID. Requer perfil ADMINISTRADOR")
        @ApiResponses({
                        @ApiResponse(responseCode = "200", description = "Usuário atualizado com sucesso"),
                        @ApiResponse(responseCode = "400", description = "Dados inválidos"),
                        @ApiResponse(responseCode = "403", description = "Acesso negado"),
                        @ApiResponse(responseCode = "404", description = "Usuário não encontrado"),
                        @ApiResponse(responseCode = "409", description = "E-mail em uso por outra conta ativa")
        })
        @PreAuthorize("hasRole('ADMINISTRADOR')")
        public ResponseEntity<UsuarioResponseDTO> atualizar(
                        @Valid @RequestBody UsuarioAtualizacaoRequestDTO u,
                        @Parameter(description = "ID do usuário") @PathVariable Integer id) {

                Usuario dados = new Usuario();
                dados.setNome(u.nome());
                dados.setEmail(u.email());
                dados.setTipoUsuario(u.tipoUsuario());
                dados.setStatus(u.status());
                Usuario atualizado = service.atualizar(id, dados);
                return ResponseEntity.ok(UsuarioMapping.toResponse(atualizado));
        }

        @DeleteMapping("/{id}")
        @Operation(summary = "Remover usuário", description = "Remove um usuário pelo ID. Requer perfil ADMINISTRADOR")
        @ApiResponses({
                        @ApiResponse(responseCode = "204", description = "Usuário removido com sucesso"),
                        @ApiResponse(responseCode = "403", description = "Acesso negado"),
                        @ApiResponse(responseCode = "404", description = "Usuário não encontrado")
        })
        @PreAuthorize("hasRole('ADMINISTRADOR')")
        public ResponseEntity<Void> removerPorId(
                        @Parameter(description = "ID do usuário") @PathVariable Integer id) {

                service.remover(id);
                return ResponseEntity.noContent().build();
        }
}
