package school.sptech.projeto_amar.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import school.sptech.projeto_amar.dto.usuario.UsuarioDetalhesDTO;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.UUID;
import java.util.stream.Collectors;

public class GerenciadorTokenJwt {
    private static final String PREFIXO_USUARIO = "usuario:";

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.validity}")
    private Long validity;

    public String generateToken(final Authentication authentication) {
        UsuarioDetalhesDTO usuario = (UsuarioDetalhesDTO) authentication.getPrincipal();
        final String authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.joining(","));

        return Jwts.builder()
                .subject(PREFIXO_USUARIO + usuario.getId())
                .claim("authorities", authorities)
                .claim("tokenVersion", usuario.getVersaoToken())
                .id(UUID.randomUUID().toString())
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + validity * 1_000))
                .signWith(parseSecret())
                .compact();
    }

    public Integer getUsuarioId(String token) {
        String subject = getAllClaimsFromToken(token).getSubject();
        if (subject == null || !subject.startsWith(PREFIXO_USUARIO)) {
            throw new IllegalArgumentException("Token sem ID de usuário");
        }
        return Integer.valueOf(subject.substring(PREFIXO_USUARIO.length()));
    }

    public boolean validateToken(String token, UsuarioDetalhesDTO usuario) {
        Claims claims = getAllClaimsFromToken(token);
        Integer versao = claims.get("tokenVersion", Integer.class);
        return (PREFIXO_USUARIO + usuario.getId()).equals(claims.getSubject())
                && claims.getExpiration() != null
                && versao != null && versao == usuario.getVersaoToken();
    }

    private Claims getAllClaimsFromToken(String token) {
        return Jwts.parser()
                .verifyWith(parseSecret())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private SecretKey parseSecret() {
        return Keys.hmacShaKeyFor(Decoders.BASE64.decode(this.secret));
    }
}
