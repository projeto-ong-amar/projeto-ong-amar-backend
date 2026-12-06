package school.sptech.projeto_amar.service;

import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import school.sptech.projeto_amar.domain.Usuario;
import school.sptech.projeto_amar.dto.usuario.UsuarioDetalhesDTO;
import school.sptech.projeto_amar.repository.UsuarioRepository;

@Service
public class AutenticacaoService implements UserDetailsService {
    private final UsuarioRepository usuarioRepository;

    public AutenticacaoService(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    public UsuarioDetalhesDTO loadUserByUsername(String email) throws UsernameNotFoundException {
        Usuario usuario = usuarioRepository.findByEmailAndStatus(email, "ATIVO")
                .orElseThrow(() -> new UsernameNotFoundException("Usuário ativo não encontrado"));
        return new UsuarioDetalhesDTO(usuario);
    }

    public UsuarioDetalhesDTO carregarPorId(Integer id) {
        Usuario usuario = usuarioRepository.findByIdAndStatus(id, "ATIVO")
                .orElseThrow(() -> new UsernameNotFoundException("Usuário ativo não encontrado"));
        return new UsuarioDetalhesDTO(usuario);
    }
}
