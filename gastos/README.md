# Anotado: controle de gastos familiares

Projeto Integrador (Senac): web responsiva para um casal registrar gastos, dividir as despesas da casa e ver o acerto do mês. Esta versão cobre as **etapas 2 e 3** do roteiro: login, cadastro manual, filtros, totais, divisão com centavo e acerto. O cadastro por foto (OCR) é a etapa 4.

**Stack:** Java 21 · Spring Boot 3.5 · Spring Security + JWT · JDBC (`JdbcClient`) · Flyway · PostgreSQL (Supabase) · HTML/CSS/JS sem framework, servido pelo próprio Spring · Docker para o Railway.

## Estrutura

```
src/main/java/br/com/gastosfamiliares/
  auth/        POST /api/auth/login, POST /api/auth/cadastro, GET /api/auth/eu (+ limite de tentativas)
  familia/     GET /api/familia, POST /api/familia/novo-codigo, GET /api/convites/{codigo}
  seguranca/   JWT (geração, filtro, configuração)
  pessoa/      GET /api/pessoas
  categoria/   GET /api/categorias
  despesa/     CRUD + filtros; RegrasDespesa e DivisorParcelas (regras puras, sem Spring)
  resumo/      GET /api/resumo (totais, por categoria, por pessoa e acerto)
  config/      contas de teste (APP_SEED=true)
src/main/resources/
  db/migration/V1__schema.sql   tabelas, gatilho que confere as parcelas, RLS do Supabase
  db/migration/V2__familias_e_convite.sql   código de convite e limite de duas pessoas por família
  static/                       a web (index.html, css/app.css, js/app.js)
```

## Contas e famílias

- **Criar conta:** a pessoa cria a conta e, no mesmo passo, cria uma família nova (dando um nome) ou entra numa família existente com o código de convite.
- **Convite:** cada família tem um código de 6 caracteres sem letras ambíguas (sem 0/O, 1/I). A tela Família mostra o código e copia o link `/#/cadastro?convite=CODIGO`, que já abre o cadastro com o código preenchido. "Gerar outro código" invalida o anterior.
- **Limite:** no máximo duas pessoas por família (o serviço trava a família com `FOR UPDATE` e um gatilho no banco confere de novo). Com uma pessoa só, a divisão fica desligada até a outra entrar.
- **Login:** 5 senhas erradas para o mesmo e-mail em 15 minutos bloqueiam novas tentativas desse e-mail (429).

## Comprovante (foto da nota)

Sem IA: o **Tesseract** (OCR, idioma `por`) transforma a foto em texto e um algoritmo nosso (`ExtratorComprovante`) procura os dados. A pessoa sempre confere antes de salvar.

- **Fluxo:** "Fotografar ou enviar comprovante" na tela Anotar → o app envia a foto (`POST /api/comprovantes`), mostra o que leu e preenche valor, data, descrição e categoria em azul. "Trocar foto" lê de novo sem apagar o que a pessoa já digitou; "Remover comprovante" volta ao lançamento manual. Só ao salvar (`POST /api/comprovantes/{id}/confirmar`) a despesa nasce com origem `FOTO`. Comprovante não confirmado é apagado depois de 24 h.
- **Valor:** cada linha ganha um papel (TOTAL, A PAGAR, SUBTOTAL, DESCONTO, PAGAMENTO, TROCO...). O candidato soma pontos por rótulo e por contas que fecham (subtotal − desconto, pago − troco). **Nunca é "o maior valor da nota"**, porque o maior costuma ser o valor pago em dinheiro. Confiança ALTA = rótulo + pelo menos uma conta que bate; MÉDIA = só rótulo; sem nada, o campo fica vazio e o app pede outra foto.
- **Data:** primeira data válida, nunca no futuro nem mais de 3 anos atrás. **CNPJ** e **chave da NFC-e** (44 dígitos) só valem se o dígito verificador bater.
- **Categoria:** 1º a memória da família (o mesmo CNPJ ou nome já lançado), 2º palavras-chave (SUPERMERCADO, POSTO, DROGARIA...), senão nenhuma: o app não chuta "Outros".
- **Duplicidade:** mesma foto (SHA-256), mesma chave de NFC-e ou mesmo valor + data no mesmo estabelecimento geram aviso. Salvar assim mesmo exige confirmação (a API responde 409 até lá), porque compras diferentes podem ter o mesmo valor.
- **Imagem:** guardada no banco (`bytea`), até 10 MB, só JPG ou PNG conferidos pelos bytes. O celular reduz a foto para 2000 px antes de enviar; PNG pequeno vai como está (recomprimir borra letra miúda).
- **No seu computador:** instale o Tesseract com o pacote de português (Windows: instalador do UB Mannheim marcando "Portuguese"; Linux: `apt install tesseract-ocr tesseract-ocr-por`). Se o executável não estiver no PATH, aponte com `OCR_COMANDO`. No Railway o `Dockerfile` já instala.

## Rodar no seu computador

Precisa de Java 21 e Maven 3.9 (ou o IntelliJ, que já traz o Maven).

1. **Banco.** Use um projeto do Supabase (passo a passo abaixo) ou um PostgreSQL local (`createdb gastos`).
2. **Variáveis.** Copie `.env.example` e preencha. No IntelliJ: Run > Edit Configurations > Environment variables. No terminal (PowerShell):
   ```powershell
   $env:DATABASE_URL="jdbc:postgresql://localhost:5432/gastos"; $env:DB_USER="postgres"; $env:DB_PASSWORD="postgres"
   $env:JWT_SECRET="um-segredo-qualquer-com-mais-de-32-caracteres"; $env:APP_SEED="true"
   mvn spring-boot:run
   ```
3. Abra `http://localhost:8080` e entre com `ana@teste.com` / `senha123`.

Na primeira vez o Flyway cria as tabelas sozinho.

## Testes

```bash
createdb gastos_test          # banco só de teste: os testes APAGAM os dados dele
mvn test
```

- `DivisorParcelasTest`, `RegrasDespesaTest`, `AcertoTest`: regras puras (centavo, percentuais, validações, frase do acerto).
- `ExtratorComprovanteTest`, `SugestorCategoriaTest`: o algoritmo do comprovante contra textos que o Tesseract leu de notas de teste (em `src/test/resources/ocr/`): nota do enunciado, foto torta, NFC-e, valor na linha de baixo, foto cortada e borrada.
- `ApiIntegracaoTest`: a API inteira contra o PostgreSQL de `TEST_DB_URL` (padrão `localhost:5432/gastos_test`, usuário e senha `postgres`). Cobre login, isolamento entre famílias, o caso Ana e Bruno, edição, exclusão, mês pela data da compra, centavo e filtros.

Sem PostgreSQL local, crie um segundo projeto no Supabase só para testes e passe `TEST_DB_URL`, `TEST_DB_USER` e `TEST_DB_PASSWORD`.

## Supabase

1. Crie o projeto e anote a senha do banco.
2. Clique em **Connect** e escolha **Session pooler** (o "Direct connection" é só IPv6 e costuma falhar no Railway e em redes de casa).
3. Monte as variáveis a partir dela:
   - `DATABASE_URL` = `jdbc:postgresql://<host-do-pooler>:5432/postgres?sslmode=require`
   - `DB_USER` = `postgres.<project-ref>` (o usuário que aparece na string do pooler)
   - `DB_PASSWORD` = a senha do banco
4. Não precisa rodar SQL à mão: o Flyway cria tudo ao subir a aplicação. A migração liga o RLS em todas as tabelas, o que fecha a API REST pública do Supabase; só o backend acessa os dados.

## Railway

1. Suba o projeto para um repositório no GitHub.
2. No Railway: **New Project > Deploy from GitHub repo**. Ele encontra o `Dockerfile` sozinho.
3. Em **Variables**, cadastre `DATABASE_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET` e, na primeira vez, `APP_SEED=true`.
4. Em **Settings > Networking**, gere um domínio. A porta vem na variável `PORT`, que a aplicação já lê.
5. Abra o domínio no celular e faça o teste da etapa 2.

Depois que as contas existirem, `APP_SEED` pode ficar `false`.

## Decisões que valem para a apresentação

- **Dinheiro em centavos** (`BIGINT` no banco, `long` no Java). Nada de `double`.
- **Centavo da divisão:** quem pagou fica com o centavo a mais. R$ 99,99 meio a meio pago por Ana dá Ana R$ 50,00 e Bruno R$ 49,99. Nos percentuais vale o maior resto.
- **Mês pela data da compra:** `data_compra` é `DATE`, sem fuso. O resumo nunca usa a data de cadastro.
- **Totais nunca são gravados:** resumo e acerto são calculados na hora, então editar ou excluir já atualiza tudo.
- **O banco também defende as regras:** um gatilho confere no COMMIT se as parcelas somam o valor e chaves compostas impedem pagador de outra família.
- **Isolamento:** a família vem sempre do token, nunca da requisição. Id de outra família devolve 404.
