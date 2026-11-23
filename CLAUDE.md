# TF — Trabalho Final de APA

Algoritmo para o Wave Order Picking Problem do desafio Mercado Livre / SBPO 2025,
desenvolvido pelo grupo para a disciplina de Análise e Projeto de Algoritmos. A nota
da solução é competitiva (proporcional à melhor da turma) e há apresentação de 5
minutos; o enunciado está em `docs/enunciado.md`.

## Stack

- Java 17 + Maven, sobre o esqueleto oficial (`Challenge`, `ChallengeSolver`,
  `ChallengeSolution`). A lógica de resolução vai em `ChallengeSolver`.
- Checker oficial em Python 3.8+ (numpy): `python checker.py <instancia> <solucao>`.
- Solver (CPLEX 22.11, OR-Tools 9.11) e meta-heurística: opcionais, ainda não
  escolhidos.

## Comandos

- Compilar: `mvn clean package -DskipTests`
- Rodar o benchmark: `python run_challenge.py <pasta_do_pom> <instancias> <saida>`
- Validar uma solução: `python checker.py <instancia> <solucao>`
- Testes: ainda não há suíte.

## Estrutura

- `docs/` — enunciado, ADRs e configuração dos agentes.
- `repo_oficial/challenge-sbpo-2025/` — clone local do repositório oficial, só como
  referência (checker, `datasets/a|b|x`, `best_solutions/best_objectives.csv`). Não
  é versionado aqui.

## Restrições

- Formato de saída estrito; solução infactível no checker vale zero na instância.
- 600s por instância.
- Semente fixa no código do grupo, para reproduzir o resultado na banca.
- Nunca editar os arquivos de instância do repositório oficial.

Domínio e glossário em `CONTEXT.md`; decisões em `docs/adr/`.

## Agent skills

### Issue tracker

Issues no GitHub (via `gh`). Ver `docs/agents/issue-tracker.md`.

### Triage labels

Vocabulário padrão de cinco papéis. Ver `docs/agents/triage-labels.md`.

### Domain docs

Single-context. Ver `docs/agents/domain.md`.
