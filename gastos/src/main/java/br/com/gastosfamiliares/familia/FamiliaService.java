package br.com.gastosfamiliares.familia;

import br.com.gastosfamiliares.comum.Erros.RegraException;
import br.com.gastosfamiliares.comum.Usuario;
import br.com.gastosfamiliares.pessoa.PessoaRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class FamiliaService {

    public static final int MAXIMO_PESSOAS = 2;

    public record Cadastro(String nome, String email, String senha, String nomeFamilia, String codigoConvite) {
    }

    public record DadosFamilia(UUID id, String nome, String codigoConvite, List<PessoaRepository.Pessoa> membros,
                               boolean completa) {
    }

    /** O que a tela de cadastro mostra ao abrir um link de convite. */
    public record Convite(String nomeFamilia, boolean temVaga) {
    }

    private final FamiliaRepository familias;
    private final PessoaRepository pessoas;
    private final PasswordEncoder encoder;

    public FamiliaService(FamiliaRepository familias, PessoaRepository pessoas, PasswordEncoder encoder) {
        this.familias = familias;
        this.pessoas = pessoas;
        this.encoder = encoder;
    }

    /**
     * Cria a conta e, no mesmo passo, cria uma família nova ou entra numa existente pelo código.
     * Uma conta sempre pertence a uma família (familia_id é obrigatório).
     */
    @Transactional
    public Usuario cadastrar(Cadastro c) {
        String email = c.email().trim().toLowerCase();
        if (pessoas.existeEmail(email)) {
            throw new RegraException("Já existe uma conta com este e-mail.");
        }

        UUID familiaId;
        boolean querEntrar = c.codigoConvite() != null && !c.codigoConvite().isBlank();
        if (querEntrar) {
            String codigo = CodigoConvite.normalizar(c.codigoConvite());
            var familia = codigo == null ? null : familias.porCodigoTravando(codigo).orElse(null);
            if (familia == null) {
                throw new RegraException("Código de convite inválido. Confira com quem te convidou.");
            }
            if (familias.contarMembros(familia.id()) >= MAXIMO_PESSOAS) {
                throw new RegraException("Esta família já tem duas pessoas.");
            }
            familiaId = familia.id();
        } else {
            String nomeFamilia = c.nomeFamilia() == null ? "" : c.nomeFamilia().trim();
            if (nomeFamilia.isEmpty()) {
                throw new RegraException("Dê um nome para a família ou use um código de convite.");
            }
            familiaId = familias.criar(nomeFamilia, familias.novoCodigoLivre());
        }

        String nome = c.nome().trim();
        try {
            pessoas.criarPessoa(familiaId, nome, email, encoder.encode(c.senha()));
        } catch (DuplicateKeyException e) {
            // Duas contas com o mesmo e-mail criadas ao mesmo tempo: o índice único do banco decide
            throw new RegraException("Já existe uma conta com este e-mail.");
        }
        var criada = pessoas.porEmail(email).orElseThrow();
        return new Usuario(criada.id(), familiaId, criada.nome());
    }

    public DadosFamilia dados(Usuario u) {
        var familia = familias.porId(u.familiaId());
        var membros = pessoas.daFamilia(u.familiaId());
        return new DadosFamilia(familia.id(), familia.nome(), familia.codigoConvite(), membros,
                membros.size() >= MAXIMO_PESSOAS);
    }

    @Transactional
    public DadosFamilia novoCodigo(Usuario u) {
        familias.trocarCodigo(u.familiaId(), familias.novoCodigoLivre());
        return dados(u);
    }

    public Convite convite(String codigoDigitado) {
        String codigo = CodigoConvite.normalizar(codigoDigitado);
        var familia = codigo == null ? null : familias.porCodigo(codigo).orElse(null);
        if (familia == null) {
            throw new RegraException("Código de convite inválido. Confira com quem te convidou.");
        }
        return new Convite(familia.nome(), familias.contarMembros(familia.id()) < MAXIMO_PESSOAS);
    }
}
