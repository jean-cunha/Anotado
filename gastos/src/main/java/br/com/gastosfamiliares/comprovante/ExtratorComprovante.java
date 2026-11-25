package br.com.gastosfamiliares.comprovante;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lê o texto que o OCR tirou da foto e acha os dados que o app precisa. Sem IA: só regras.
 *
 * O valor da compra NUNCA é "o maior valor da nota" (num cupom pago em dinheiro, o maior valor é o
 * dinheiro entregue). Cada linha ganha um papel pelo rótulo (total, subtotal, desconto, pagamento,
 * troco...) e cada valor candidato ganha pontos:
 *   +3 rótulo "VALOR A PAGAR"   +2 rótulo "TOTAL"
 *   +2 se bater com SUBTOTAL - DESCONTO (+ ACRÉSCIMO)
 *   +2 se bater com RECEBIDO - TROCO    +1 se bater com o valor pago (sem troco)
 *   +2 rótulo "VALOR" sozinho (comprovante de Pix/transferência)
 *   +1 se for o único valor em dinheiro de um comprovante de Pix/transferência
 * Vence quem tiver mais pontos. Confiança ALTA = rótulo + pelo menos uma conferência independente.
 */
public final class ExtratorComprovante {

    public enum Confianca { ALTA, MEDIA, NENHUMA }

    public record Leitura(Long valorCentavos, Confianca confianca, List<String> conferencias,
                          LocalDate dataCompra, String cnpj, String chaveNfce, String estabelecimento,
                          String textoNormalizado) {
    }

    enum Papel { IGNORAR, TROCO, PAGAMENTO, DESCONTO, ACRESCIMO, SUBTOTAL, A_PAGAR, TOTAL, VALOR, NENHUM }

    private static final long VALOR_MAXIMO = 100_000_000L; // R$ 1.000.000,00

    // 1.234,56 | 160,00 | 160.00 (ponto como decimal só quando não há vírgula)
    private static final Pattern DINHEIRO_VIRGULA = Pattern.compile("(?<![\\d.,])(\\d{1,3}(?:\\.\\d{3})+|\\d+)\\s?,\\s?(\\d{2})(?!\\d)");
    private static final Pattern DINHEIRO_PONTO = Pattern.compile("(?<![\\d.,])(\\d+)\\.(\\d{2})(?![\\d.])");
    private static final Pattern DATA = Pattern.compile("(?<!\\d)(\\d{2})[/.-](\\d{2})[/.-](\\d{4}|\\d{2})(?!\\d)");
    // O OCR às vezes troca o ponto por vírgula ("37.531,846/0001-68"); o dígito verificador barra o que não for CNPJ
    private static final Pattern CNPJ = Pattern.compile("(?<!\\d)(\\d{2})[.,]?(\\d{3})[.,]?(\\d{3})\\s?/?\\s?(\\d{4})\\s?-?\\s?(\\d{2})(?!\\d)");
    // "06 set 2023", "6 de setembro de 2023", "06/SET/2023"
    private static final Pattern DATA_POR_EXTENSO = Pattern.compile(
            "(?<!\\d)(\\d{1,2})\\s*(?:DE\\s+|/)?(JAN|FEV|MAR|ABR|MAI|JUN|JUL|AGO|SET|OUT|NOV|DEZ)[A-Z]*\\.?\\s*(?:DE\\s+|/)?(\\d{4})(?!\\d)");
    private static final List<String> MESES = List.of("JAN", "FEV", "MAR", "ABR", "MAI", "JUN", "JUL", "AGO", "SET", "OUT", "NOV", "DEZ");
    // Rótulo "VALOR" de comprovante de Pix, com as leituras tortas comuns do OCR ("WBLOR", "VAL0R")
    private static final Pattern ROTULO_VALOR = Pattern.compile(
            "^[VW][A4B]?L[O0]R(?:\\s+(?:DA TRANSFERENCIA|TRANSFERIDO|ENVIADO|DO PAGAMENTO|DA TRANSACAO|DO PIX))?\\s*[:.]?\\s*(?:R\\s?\\$|RS)?\\s*([\\dO][\\dO.,\\s]*)?$");
    private static final Pattern DOCUMENTO_TRANSFERENCIA = Pattern.compile(
            "COMPROVANTE.*\\b(PIX|TRANSFERENCIA|TED)\\b|\\bPIX (ENVIADO|REALIZADO|EFETUADO)\\b|TRANSFERENCIA (REALIZADA|ENVIADA|EFETUADA)");
    private static final Pattern PAGO_PARA = Pattern.compile("^(?:\\S{1,6}\\s+)?PARA\\s*:\\s*(.+)$");
    private static final Pattern ROTULO_FAVORECIDO = Pattern.compile("^(?:FAVORECIDO|RECEBEDOR|DESTINATARIO|BENEFICIARIO)\\b\\s*:?\\s*(.*)$");
    private static final Pattern SECAO_FAVORECIDO = Pattern.compile("(DESTINATARIO|RECEBEDOR|FAVORECIDO|QUEM RECEBEU|BENEFICIARIO)");
    private static final Pattern PALAVRA_TOTAL = Pattern.compile("\\bTOTAL\\b");
    private static final Pattern PALAVRA_PIX = Pattern.compile("\\bPIX\\b");
    private static final Pattern PALAVRA_TROCO = Pattern.compile("\\bTROCO\\b");
    private static final Set<String> SUFIXOS_EMPRESA = Set.of("ME", "SA", "EPP", "LTDA", "EIRELI", "MEI");
    private static final List<String> NAO_E_NOME = List.of("DOCUMENTO", "NFC", "CUPOM", "NOTA FISCAL", "CONSUMIDOR",
            "CNPJ", "RUA ", "AV ", "AV.", "AVENIDA", "ENDERECO", "INSCRICAO", "IE:", "CPF");

    private ExtratorComprovante() {
    }

    public static Leitura extrair(String textoOcr, LocalDate hoje) {
        List<String> linhas = normalizarLinhas(textoOcr == null ? "" : textoOcr);
        boolean transferencia = linhas.stream().anyMatch(l -> DOCUMENTO_TRANSFERENCIA.matcher(l).find());
        Valor valor = acharValor(linhas, transferencia);
        String estabelecimento = transferencia ? acharFavorecido(linhas) : acharEstabelecimento(linhas);
        return new Leitura(valor.centavos, valor.confianca, valor.conferencias, acharData(linhas, hoje),
                acharCnpj(linhas), acharChave(linhas), estabelecimento, String.join("\n", linhas));
    }

    // ---------- normalização ----------

    /** Maiúsculas, sem acento, sem moldura de OCR ("|", ":" soltos) nas pontas; descarta linhas vazias. */
    static List<String> normalizarLinhas(String texto) {
        List<String> saida = new ArrayList<>();
        for (String bruta : texto.split("\\R")) {
            String s = Normalizer.normalize(bruta, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
            s = s.toUpperCase(Locale.ROOT).replace('“', '"').replace('”', '"');
            s = s.replaceAll("^[\\s|:;'\"!*_=~-]+", "").replaceAll("[\\s|:;'\"!*_=~]+$", "").replaceAll("\\s+", " ");
            if (!s.isBlank()) {
                saida.add(s);
            }
        }
        return saida;
    }

    /** Versão da linha só para achar rótulos: o OCR costuma trocar O por 0 e I por 1 ("T0TAL"). */
    static String rotulo(String linha) {
        StringBuilder sb = new StringBuilder(linha.length());
        for (int i = 0; i < linha.length(); i++) {
            char c = linha.charAt(i);
            boolean entreLetras = i > 0 && i < linha.length() - 1
                    && Character.isLetter(linha.charAt(i - 1)) && Character.isLetter(linha.charAt(i + 1));
            sb.append(entreLetras && c == '0' ? 'O' : entreLetras && c == '1' ? 'I' : c);
        }
        return sb.toString();
    }

    // ---------- valor ----------

    /** Todos os valores em dinheiro da linha, na ordem em que aparecem. */
    static List<Long> valoresDaLinha(String linha) {
        List<Long> valores = new ArrayList<>();
        Matcher m = DINHEIRO_VIRGULA.matcher(linha);
        while (m.find()) {
            valores.add(Long.parseLong(m.group(1).replace(".", "")) * 100 + Long.parseLong(m.group(2)));
        }
        if (valores.isEmpty()) {
            Matcher p = DINHEIRO_PONTO.matcher(linha);
            while (p.find()) {
                valores.add(Long.parseLong(p.group(1)) * 100 + Long.parseLong(p.group(2)));
            }
        }
        valores.removeIf(v -> v <= 0 || v > VALOR_MAXIMO);
        return valores;
    }

    static Papel papel(String linha) {
        String r = rotulo(linha);
        if (r.contains("ITENS") || r.contains("TRIBUTO") || r.contains("LEI 12") || r.contains("IMPOSTO")
                || r.contains("APROX") || r.contains("QTD") || r.contains("VL TOTAL") || r.contains("VL. TOTAL")) {
            return Papel.IGNORAR;
        }
        if (PALAVRA_TROCO.matcher(r).find()) {
            return Papel.TROCO;
        }
        if (ROTULO_VALOR.matcher(r).matches()) {
            return Papel.VALOR;
        }
        if (r.contains("RECEBIDO") || r.contains("VALOR PAGO") || r.contains("DINHEIRO") || r.contains("CARTAO")
                || r.contains("CREDITO") || r.contains("DEBITO") || PALAVRA_PIX.matcher(r).find()) {
            return Papel.PAGAMENTO;
        }
        if (r.contains("DESCONTO") || r.contains("DESC.")) {
            return Papel.DESCONTO;
        }
        if (r.contains("ACRESCIMO")) {
            return Papel.ACRESCIMO;
        }
        if (r.contains("SUBTOTAL") || r.contains("SUB TOTAL") || r.contains("SUB-TOTAL")) {
            return Papel.SUBTOTAL;
        }
        if (r.contains("A PAGAR")) {
            return Papel.A_PAGAR;
        }
        if (PALAVRA_TOTAL.matcher(r).find()) {
            return Papel.TOTAL;
        }
        return Papel.NENHUM;
    }

    private record Valor(Long centavos, Confianca confianca, List<String> conferencias) {
    }

    private static final class Candidato {
        int pontos;
        boolean temRotulo;
        final List<String> conferencias = new ArrayList<>();
    }

    private static Valor acharValor(List<String> linhas, boolean transferencia) {
        Map<Papel, List<Long>> porPapel = new LinkedHashMap<>();
        for (int i = 0; i < linhas.size(); i++) {
            Papel p = papel(linhas.get(i));
            if (p == Papel.NENHUM || p == Papel.IGNORAR) {
                continue;
            }
            List<Long> valores = p == Papel.VALOR ? valoresDaLinha(zerosLidosComoO(linhas.get(i))) : valoresDaLinha(linhas.get(i));
            // "VALOR A PAGAR R$" numa linha e "146,25" na de baixo
            boolean rotuloDeTotal = p == Papel.A_PAGAR || p == Papel.TOTAL || p == Papel.SUBTOTAL || p == Papel.VALOR;
            if (valores.isEmpty() && rotuloDeTotal && i + 1 < linhas.size() && papel(linhas.get(i + 1)) == Papel.NENHUM) {
                valores = valoresDaLinha(linhas.get(i + 1));
            }
            if (!valores.isEmpty()) {
                porPapel.computeIfAbsent(p, k -> new ArrayList<>()).add(valores.get(valores.size() - 1));
            }
        }

        Map<Long, Candidato> candidatos = new LinkedHashMap<>();
        for (Long v : porPapel.getOrDefault(Papel.A_PAGAR, List.of())) {
            Candidato c = candidatos.computeIfAbsent(v, k -> new Candidato());
            c.pontos += 3;
            c.temRotulo = true;
        }
        for (Long v : porPapel.getOrDefault(Papel.TOTAL, List.of())) {
            Candidato c = candidatos.computeIfAbsent(v, k -> new Candidato());
            c.pontos += 2;
            c.temRotulo = true;
        }
        for (Long v : porPapel.getOrDefault(Papel.VALOR, List.of())) {
            Candidato c = candidatos.computeIfAbsent(v, k -> new Candidato());
            c.pontos += 2;
            c.temRotulo = true;
        }

        List<Long> descontos = porPapel.getOrDefault(Papel.DESCONTO, List.of());
        List<Long> acrescimos = porPapel.getOrDefault(Papel.ACRESCIMO, List.of());
        long desconto = descontos.isEmpty() ? 0 : descontos.get(descontos.size() - 1);
        long acrescimo = acrescimos.isEmpty() ? 0 : acrescimos.get(acrescimos.size() - 1);
        if (desconto > 0 || acrescimo > 0) {
            // A base pode vir como SUBTOTAL ou, no padrão NFC-e, como "VALOR TOTAL" bruto
            List<Long> bases = new ArrayList<>(porPapel.getOrDefault(Papel.SUBTOTAL, List.of()));
            bases.addAll(porPapel.getOrDefault(Papel.TOTAL, List.of()));
            for (Long base : bases) {
                long v = base - desconto + acrescimo;
                if (v > 0) {
                    pontuar(candidatos, v, 2, String.format("%s - %s%s = %s", fmt(base), fmt(desconto),
                            acrescimo > 0 ? " + " + fmt(acrescimo) : "", fmt(v)));
                }
            }
        } else {
            for (Long sub : porPapel.getOrDefault(Papel.SUBTOTAL, List.of())) {
                pontuar(candidatos, sub, 1, "subtotal sem desconto: " + fmt(sub));
            }
        }

        List<Long> pagamentos = porPapel.getOrDefault(Papel.PAGAMENTO, List.of());
        List<Long> trocos = porPapel.getOrDefault(Papel.TROCO, List.of());
        long troco = trocos.isEmpty() ? 0 : trocos.get(trocos.size() - 1);
        for (Long pago : pagamentos.stream().distinct().toList()) {
            if (troco > 0 && pago > troco) {
                pontuar(candidatos, pago - troco, 2, String.format("%s - %s de troco = %s", fmt(pago), fmt(troco), fmt(pago - troco)));
            } else if (troco == 0) {
                pontuar(candidatos, pago, 1, "igual ao valor pago (" + fmt(pago) + ")");
            }
        }

        // Comprovante de Pix tem um valor só: se o candidato é o único valor em dinheiro do texto, isso conta.
        // Num cupom fiscal não vale (foto cortada mostrando só o TOTAL continua confiança média).
        List<Long> todos = new ArrayList<>();
        for (String linha : linhas) {
            if (papel(linha) != Papel.IGNORAR) {
                todos.addAll(valoresDaLinha(papel(linha) == Papel.VALOR ? zerosLidosComoO(linha) : linha));
            }
        }
        if (transferencia && todos.stream().distinct().count() == 1 && candidatos.containsKey(todos.get(0))
                && candidatos.get(todos.get(0)).temRotulo) {
            pontuar(candidatos, todos.get(0), 1, "único valor do comprovante");
        }

        // Escolha: mais pontos; empate fica com quem tem rótulo de total; depois o que apareceu primeiro
        Long melhor = null;
        Candidato vencedor = null;
        for (Map.Entry<Long, Candidato> e : candidatos.entrySet()) {
            Candidato c = e.getValue();
            if (vencedor == null || c.pontos > vencedor.pontos
                    || (c.pontos == vencedor.pontos && c.temRotulo && !vencedor.temRotulo)) {
                melhor = e.getKey();
                vencedor = c;
            }
        }
        if (vencedor == null || vencedor.pontos < 1) {
            return new Valor(null, Confianca.NENHUMA, List.of());
        }
        // ALTA só quando o rótulo de total E uma conta independente concordam; o resto é MEDIA (pessoa confere)
        Confianca conf = vencedor.temRotulo && !vencedor.conferencias.isEmpty() ? Confianca.ALTA : Confianca.MEDIA;
        return new Valor(melhor, conf, List.copyOf(vencedor.conferencias));
    }

    /** Na linha do rótulo VALOR, "24,OO" é "24,00": O entre dígitos ou depois da vírgula vira zero. */
    static String zerosLidosComoO(String linha) {
        return linha.replaceAll("(?<=[\\d,])O", "0").replaceAll("(?<=[\\d,]0)O", "0");
    }

    private static void pontuar(Map<Long, Candidato> candidatos, long valor, int pontos, String conferencia) {
        Candidato c = candidatos.computeIfAbsent(valor, k -> new Candidato());
        c.pontos += pontos;
        c.conferencias.add(conferencia);
    }

    static String fmt(long centavos) {
        return String.format("%d,%02d", centavos / 100, centavos % 100);
    }

    // ---------- data ----------

    /**
     * Primeira data que não esteja no futuro, preferindo os últimos 3 anos (data de fabricação, validade
     * e outras datas antigas da nota ficam para trás). Sem nenhuma recente, aceita até 10 anos: a tela
     * avisa quando a data é antiga.
     */
    private static LocalDate acharData(List<String> linhas, LocalDate hoje) {
        LocalDate antiga = null;
        for (String linha : linhas) {
            for (LocalDate d : datasDaLinha(linha)) {
                if (d.isAfter(hoje)) {
                    continue;
                }
                if (d.isAfter(hoje.minusYears(3))) {
                    return d;
                }
                if (antiga == null && d.isAfter(hoje.minusYears(10))) {
                    antiga = d;
                }
            }
        }
        return antiga;
    }

    static List<LocalDate> datasDaLinha(String linha) {
        List<LocalDate> datas = new ArrayList<>();
        Matcher m = DATA.matcher(linha);
        while (m.find()) {
            adicionarData(datas, m.group(3), Integer.parseInt(m.group(2)), m.group(1));
        }
        Matcher e = DATA_POR_EXTENSO.matcher(linha);
        while (e.find()) {
            adicionarData(datas, e.group(3), MESES.indexOf(e.group(2)) + 1, e.group(1));
        }
        return datas;
    }

    private static void adicionarData(List<LocalDate> datas, String anoTexto, int mes, String dia) {
        int ano = Integer.parseInt(anoTexto);
        if (ano < 100) {
            ano += 2000;
        }
        try {
            datas.add(LocalDate.of(ano, mes, Integer.parseInt(dia)));
        } catch (DateTimeException e) {
            // 31/02, 45/13... lixo do OCR: segue procurando
        }
    }

    // ---------- CNPJ e chave de acesso ----------

    private static String acharCnpj(List<String> linhas) {
        for (String linha : linhas) {
            Matcher m = CNPJ.matcher(linha);
            while (m.find()) {
                String cnpj = m.group(1) + m.group(2) + m.group(3) + m.group(4) + m.group(5);
                if (cnpjValido(cnpj)) {
                    return cnpj;
                }
            }
        }
        return null;
    }

    static boolean cnpjValido(String c) {
        if (c == null || !c.matches("\\d{14}") || c.chars().distinct().count() == 1) {
            return false;
        }
        return dvCnpj(c.substring(0, 12), new int[]{5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2}) == c.charAt(12) - '0'
                && dvCnpj(c.substring(0, 13), new int[]{6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2}) == c.charAt(13) - '0';
    }

    private static int dvCnpj(String numeros, int[] pesos) {
        int soma = 0;
        for (int i = 0; i < pesos.length; i++) {
            soma += (numeros.charAt(i) - '0') * pesos[i];
        }
        int resto = soma % 11;
        return resto < 2 ? 0 : 11 - resto;
    }

    /** Chave da NFC-e: 44 dígitos (às vezes quebrada em duas linhas) com dígito verificador módulo 11. */
    private static String acharChave(List<String> linhas) {
        StringBuilder digitos = new StringBuilder();
        for (String linha : linhas) {
            String semEspaco = linha.replaceAll("[\\s.]", "");
            if (semEspaco.length() >= 8 && semEspaco.chars().filter(Character::isDigit).count() >= semEspaco.length() * 0.9) {
                digitos.append(semEspaco.replaceAll("\\D", ""));
            } else {
                digitos.append('#'); // separa blocos que não são da chave
            }
        }
        for (String bloco : digitos.toString().split("#")) {
            for (int i = 0; i + 44 <= bloco.length(); i++) {
                String chave = bloco.substring(i, i + 44);
                if (chaveValida(chave)) {
                    return chave;
                }
            }
        }
        return null;
    }

    static boolean chaveValida(String chave) {
        if (chave == null || !chave.matches("\\d{44}")) {
            return false;
        }
        int soma = 0;
        int peso = 2;
        for (int i = 42; i >= 0; i--) {
            soma += (chave.charAt(i) - '0') * peso;
            peso = peso == 9 ? 2 : peso + 1;
        }
        int resto = soma % 11;
        int dv = resto < 2 ? 0 : 11 - resto;
        return dv == chave.charAt(43) - '0';
    }

    // ---------- estabelecimento ----------

    /**
     * Nome do estabelecimento: uma das 3 linhas acima do CNPJ (ou, sem CNPJ, das 3 primeiras),
     * que seja quase só letras e não seja cabeçalho de nota nem endereço.
     */
    private static String acharEstabelecimento(List<String> linhas) {
        int fim = Math.min(3, linhas.size());
        for (int i = 0; i < linhas.size(); i++) {
            if (linhas.get(i).contains("CNPJ") || CNPJ.matcher(linhas.get(i)).find()) {
                fim = i;
                break;
            }
        }
        for (int i = Math.max(0, fim - 3); i < fim; i++) {
            String nome = limparNome(linhas.get(i));
            if (nome != null) {
                return nome;
            }
        }
        return null;
    }

    /**
     * Comprovante de Pix/transferência: quem recebeu ("PAGO PARA: ...", "FAVORECIDO: ...", ou o "Nome"
     * da seção do destinatário). O cabeçalho é o banco de quem pagou, então nunca serve de nome aqui.
     * Nome mascarado ("**** *****") não passa no filtro e a descrição fica para a pessoa.
     */
    private static String acharFavorecido(List<String> linhas) {
        for (int i = 0; i < linhas.size(); i++) {
            String linha = linhas.get(i);
            Matcher para = PAGO_PARA.matcher(linha);
            if (para.matches()) {
                String nome = limparNome(para.group(1));
                if (nome != null) {
                    return nome;
                }
            }
            Matcher fav = ROTULO_FAVORECIDO.matcher(linha);
            if (fav.matches() || SECAO_FAVORECIDO.matcher(linha).find()) {
                String resto = fav.matches() ? fav.group(1) : "";
                if (!resto.isBlank() && !resto.startsWith("NOME")) {
                    String nome = limparNome(resto);
                    if (nome != null) {
                        return nome;
                    }
                }
                // "Nome" logo abaixo, com o valor na mesma linha ou na seguinte
                for (int j = i + 1; j < Math.min(i + 4, linhas.size()); j++) {
                    if (linhas.get(j).startsWith("NOME")) {
                        String depois = linhas.get(j).replaceFirst("^NOME\\s*:?\\s*", "");
                        String nome = limparNome(depois.isBlank() && j + 1 < linhas.size() ? linhas.get(j + 1) : depois);
                        if (nome != null) {
                            return nome;
                        }
                        break;
                    }
                }
            }
        }
        return null;
    }

    private static String limparNome(String linha) {
        for (String proibido : NAO_E_NOME) {
            if (linha.contains(proibido)) {
                return null;
            }
        }
        List<String> palavras = new ArrayList<>(Arrays.asList(linha.split(" ")));
        // Lixo de OCR no fim ("LTDA IL", "LTDA J"): palavra curta que não é sufixo de empresa
        while (!palavras.isEmpty()) {
            String ultima = palavras.get(palavras.size() - 1);
            if (ultima.length() <= 2 && !SUFIXOS_EMPRESA.contains(ultima)) {
                palavras.remove(palavras.size() - 1);
            } else {
                break;
            }
        }
        String nome = String.join(" ", palavras).trim();
        long letras = nome.chars().filter(Character::isLetter).count();
        long uteis = nome.chars().filter(ch -> Character.isLetterOrDigit(ch) || ch == ' ' || ch == '&' || ch == '.').count();
        boolean palavraLonga = palavras.stream().anyMatch(p -> p.chars().filter(Character::isLetter).count() >= 4);
        if (letras >= 6 && palavraLonga && uteis >= nome.length() * 0.9 && letras >= nome.replace(" ", "").length() * 0.7) {
            return nome;
        }
        return null;
    }
}
