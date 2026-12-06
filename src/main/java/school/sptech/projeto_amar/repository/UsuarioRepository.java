package school.sptech.projeto_amar.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import school.sptech.projeto_amar.domain.Usuario;
import school.sptech.projeto_amar.domain.enums.TipoUsuario;

import java.util.List;
import java.util.Optional;

public interface UsuarioRepository extends JpaRepository<Usuario, Integer>{
  boolean existsByEmailAndStatus(String email, String status);
  boolean existsByEmailAndStatusAndIdNot(String email, String status, Integer id);
  Optional<Usuario> findByEmailAndStatus(String email, String status);
  Optional<Usuario> findByIdAndStatus(Integer id, String status);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Usuario> findForUpdateByEmailAndStatus(String email, String status);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Usuario> findForUpdateById(Integer id);

  List<Usuario> findAllByStatus(String status);
  List<Usuario> findAllByTipoUsuarioAndStatus(TipoUsuario tipoUsuario, String status);
}
