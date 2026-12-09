# Anotado: controle de gastos familiares

Web app responsivo para um casal registrar gastos, dividir as despesas da casa e ver o acerto do mês. Projeto Integrador do curso Técnico em Informática (Senac).

## O que faz

- Conta e família no mesmo passo, com código de convite (máximo de duas pessoas por família).
- Lançamento manual, filtros e totais por categoria e por pessoa.
- Divisão ao centavo e acerto do mês.
- Leitura de comprovante por foto com OCR (Tesseract) e um extrator próprio, sem IA. A pessoa confere antes de salvar.

## Stack

Java 21 · Spring Boot 3.5 · Spring Security + JWT · JDBC · Flyway · PostgreSQL · HTML/CSS/JS puro · Docker

## Decisões de projeto

- Dinheiro em centavos inteiros, nunca `double`.
- A família vem sempre do token: id de outra família responde 404.
- Totais e acerto não são gravados; são calculados na consulta.
- Regras críticas também são conferidas pelo banco (gatilho e chaves compostas).

## Rodar

O código está na pasta [`gastos/`](gastos/). Variáveis, testes, Supabase e Railway estão em [`gastos/README.md`](gastos/README.md).

```bash
cd gastos
mvn spring-boot:run   # precisa de PostgreSQL e das variáveis de .env.example
```
