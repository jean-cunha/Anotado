package br.com.gastosfamiliares.comprovante;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SugestorCategoriaTest {

    // Mesmos termos da tabela categoria_palavra (V1)
    static final Map<Short, List<String>> TERMOS = Map.of(
            (short) 1, List.of("SUPERMERCADO", "MERCADO", "ATACAREJO", "PADARIA"),
            (short) 2, List.of("ALUGUEL", "CONDOMINIO", "ENERGIA", "INTERNET", "GAS"),
            (short) 3, List.of("POSTO", "COMBUSTIVEL", "GASOLINA", "UBER"),
            (short) 4, List.of("FARMACIA", "DROGARIA"),
            (short) 5, List.of("RESTAURANTE", "BAR", "CINEMA"));

    @Test
    @DisplayName("T5: palavra SUPERMERCADO sugere Supermercado")
    void supermercado() {
        var s = SugestorCategoria.porPalavras("SUPERMERCADO BOM PRECO LTDA\nTOTAL 150,00", TERMOS).orElseThrow();
        assertEquals(1, s.categoriaId());
        assertEquals("SUPERMERCADO", s.termo());
    }

    @Test
    @DisplayName("Posto com gasolina vai para Transporte; GAS não casa dentro de GASOLINA")
    void posto() {
        assertEquals(3, SugestorCategoria.porPalavras("POSTO CAMINHO DO SOL\nGASOLINA COMUM", TERMOS).orElseThrow().categoriaId());
    }

    @Test
    @DisplayName("BAR não casa dentro de BARBOSA")
    void palavraInteira() {
        assertTrue(SugestorCategoria.porPalavras("COMERCIAL BARBOSA", TERMOS).isEmpty());
    }

    @Test
    @DisplayName("T6: estabelecimento desconhecido ou empate -> sem sugestão")
    void semSugestao() {
        assertTrue(SugestorCategoria.porPalavras("COMERCIAL XYZ ME\nPRODUTO DIVERSO", TERMOS).isEmpty());
        assertTrue(SugestorCategoria.porPalavras("PADARIA E BAR DO ZE", TERMOS).isEmpty());
        assertTrue(SugestorCategoria.porPalavras("", TERMOS).isEmpty());
    }

    @Test
    @DisplayName("Chave da memória: CNPJ quando tem, senão o nome")
    void chave() {
        assertEquals("11222333000181", SugestorCategoria.chaveMemoria("11222333000181", "X"));
        assertEquals("LOJA DO ZE", SugestorCategoria.chaveMemoria(null, " LOJA  DO ZE "));
        assertEquals(null, SugestorCategoria.chaveMemoria(null, null));
    }
}
