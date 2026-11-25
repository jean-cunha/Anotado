package br.com.gastosfamiliares.comprovante;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Sugere a categoria pelas palavras-chave do comprovante (passo 2 da sugestão).
 * O passo 1, a memória da família por CNPJ ou nome, fica no ComprovanteService, que consulta o banco.
 * Empate ou nenhuma palavra: sem sugestão (a pessoa escolhe; nunca jogamos em "Outros" sozinhos).
 */
public final class SugestorCategoria {

    public record Sugestao(short categoriaId, String termo) {
    }

    private SugestorCategoria() {
    }

    /** @param termos categoriaId -> termos em maiúsculas e sem acento */
    public static Optional<Sugestao> porPalavras(String textoNormalizado, Map<Short, List<String>> termos) {
        if (textoNormalizado == null || textoNormalizado.isBlank()) {
            return Optional.empty();
        }
        Map<Short, Integer> contagem = new LinkedHashMap<>();
        Map<Short, String> primeiroTermo = new LinkedHashMap<>();
        for (Map.Entry<Short, List<String>> e : termos.entrySet()) {
            for (String termo : e.getValue()) {
                Pattern p = Pattern.compile("(?<![A-Z0-9])" + Pattern.quote(termo) + "(?![A-Z0-9])");
                if (p.matcher(textoNormalizado).find()) {
                    contagem.merge(e.getKey(), 1, Integer::sum);
                    primeiroTermo.putIfAbsent(e.getKey(), termo);
                }
            }
        }
        int maior = contagem.values().stream().max(Integer::compare).orElse(0);
        if (maior == 0) {
            return Optional.empty();
        }
        List<Short> empatados = contagem.entrySet().stream().filter(x -> x.getValue() == maior).map(Map.Entry::getKey).toList();
        if (empatados.size() > 1) {
            return Optional.empty();
        }
        short id = empatados.get(0);
        return Optional.of(new Sugestao(id, primeiroTermo.get(id)));
    }

    /** Chave da memória da família: o CNPJ, ou o nome sem espaços extras quando não houver CNPJ. */
    public static String chaveMemoria(String cnpj, String estabelecimento) {
        if (cnpj != null && !cnpj.isBlank()) {
            return cnpj;
        }
        if (estabelecimento == null || estabelecimento.isBlank()) {
            return null;
        }
        return estabelecimento.trim().replaceAll("\\s+", " ");
    }
}
