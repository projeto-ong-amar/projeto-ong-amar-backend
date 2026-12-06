package school.sptech.projeto_amar.exception.usuarioExceptions;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(value = HttpStatus.CONFLICT, reason = "Este e-mail já está em uso por outra conta ativa.")
public class EmailJaCadastradoException extends RuntimeException{

}
