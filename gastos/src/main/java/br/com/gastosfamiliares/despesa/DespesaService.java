package br.com.gastosfamiliares.despesa;

import br.com.gastosfamiliares.comum.Erros.NaoEncontradoException;
import br.com.gastosfamiliares.comum.Erros.RegraException;
import br.com.gastosfamiliares.comum.Usuario;
import br.com.gastosfamiliares.despesa.RegrasDespesa.Plano;
import br.com.gastosfamiliares.pessoa.PessoaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Service
public class DespesaService {

    /** "Hoje" é o dia no Brasil, não em UTC (às 22h de 31/03 ainda é 31/03). */
    public static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");

    private final DespesaRepository despesas;
    private final PessoaRepository pessoas;

    public DespesaService(DespesaRepository despesas, PessoaRepository pessoas) {
        this.despesas = despesas;
        this.pessoas = pessoas;
    }

    public List<DespesaResponse> listar(Usuario u, YearMonth mes, Short categoriaId, TipoDespesa tipo) {
        return despesas.listar(u.familiaId(), mes, categoriaId, tipo);
    }

    public DespesaResponse buscar(Usuario u, UUID id) {
        return despesas.buscar(id, u.familiaId()).orElseThrow(DespesaService::naoEncontrada);
    }

    @Transactional
    public DespesaResponse criar(Usuario u, DespesaRequest r) {
        Plano plano = planejar(u, r);
        UUID id = despesas.inserir(u.familiaId(), u.pessoaId(), r, plano);
        despesas.substituirParcelas(id, plano.parcelas());
        return buscar(u, id);
    }

    @Transactional
    public DespesaResponse atualizar(Usuario u, UUID id, DespesaRequest r) {
        // Primeiro o 404: alguém de outra família não deve receber mensagens de validação sobre este id
        if (despesas.buscar(id, u.familiaId()).isEmpty()) {
            throw naoEncontrada();
        }
        Plano plano = planejar(u, r);
        if (despesas.atualizar(id, u.familiaId(), r, plano) == 0) {
            throw naoEncontrada();
        }
        // Valor e parcelas mudam juntos; o banco confere a soma só no COMMIT.
        despesas.substituirParcelas(id, plano.parcelas());
        return buscar(u, id);
    }

    @Transactional
    public void excluir(Usuario u, UUID id) {
        if (despesas.excluir(id, u.familiaId()) == 0) {
            throw naoEncontrada();
        }
    }

    private Plano planejar(Usuario u, DespesaRequest r) {
        if (!despesas.categoriaExiste(r.categoriaId())) {
            throw new RegraException("Categoria inválida.");
        }
        List<UUID> membros = pessoas.daFamilia(u.familiaId()).stream()
                .map(PessoaRepository.Pessoa::id)
                .toList();
        return RegrasDespesa.validar(r, membros, LocalDate.now(ZONA));
    }

    private static NaoEncontradoException naoEncontrada() {
        return new NaoEncontradoException("Lançamento não encontrado.");
    }
}
