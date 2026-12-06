package school.sptech.projeto_amar.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import school.sptech.projeto_amar.domain.TokenRecuperacaoSenha;

import java.time.LocalDateTime;
import java.util.Optional;

public interface TokenRecuperacaoSenhaRepository extends JpaRepository<TokenRecuperacaoSenha, Long> {
  void deleteByUsuarioId(Integer usuarioId);

  @Query("select t.usuario.id from TokenRecuperacaoSenha t where t.tokenHash = :tokenHash")
  Optional<Integer> findUsuarioIdByTokenHash(String tokenHash);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<TokenRecuperacaoSenha> findByTokenHashAndExpiraEmAfterAndUtilizadoFalse(
      String tokenHash, LocalDateTime agora);
}
