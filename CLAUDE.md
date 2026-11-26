# TF — Trabalho Final de APA

Algoritmo para o Wave Order Picking Problem do desafio Mercado Livre / SBPO 2025,
desenvolvido pelo grupo para a disciplina de Análise e Projeto de Algoritmos. A nota
da solução é competitiva (proporcional à melhor da turma) e há apresentação de 10 a 20
minutos (≥ 5 só de formulação do problema); o enunciado está em `docs/enunciado.md`.

## Stack

- Java 17 + Maven, sobre o esqueleto oficial (`Challenge`, `ChallengeSolver`,
  `ChallengeSolution`). A lógica de resolução vai em `ChallengeSolver`.
- Checker oficial em Python 3.8+ (numpy): `python checker.py <instancia> <solucao>`.
- OR-Tools 9.11 (CP-SAT) é dependência decidida: a fase 2 (Dinkelbach) roda num
  processo filho (ADR 0001, issue #10). CPLEX fica de fora. A fase 1 é heurística em
  Java puro.

## Comandos

- Compilar: `mvn clean package -DskipTests`
- Rodar o benchmark: `python run_challenge.py <pasta_do_pom> <instancias> <saida>`
- Rodar o benchmark oficial dividido entre máquinas: `python scripts/run_benchmark.py
  --shard k/n` (condições e procedimento em `docs/benchmark.md`)
- Validar uma solução: `python checker.py <instancia> <solucao>`
- Testes: ainda não há suíte.

## Estrutura

Raiz = template oficial do desafio, copiado sem alterar (regulamento §4):

- `checker.py`, `run_challenge.py`, `pom.xml`, `src/` — estrutura oficial; a lógica
  vai só em `ChallengeSolver.java` (o `pom.xml` só muda se usar CPLEX/OR-Tools).
- `datasets/a|b|x` — instâncias oficiais (imutáveis).
- `best_solutions/best_objectives.csv` — valores de referência.
- `docs/` — enunciado, ADRs, grills e configuração dos agentes.
- `repo_oficial/` — clone antigo, ignorado pelo git; redundante agora.

## Restrições

- Formato de saída estrito; solução infactível no checker vale zero na instância.
- 600s por instância.
- Semente fixa no código do grupo, para reproduzir o resultado na banca.
- Nunca editar os arquivos de `datasets/`.

Domínio e glossário em `CONTEXT.md`; decisões em `docs/adr/`.

## Agent skills

### Issue tracker

Issues no GitHub (via `gh`). Ver `docs/agents/issue-tracker.md`.

### Triage labels

Vocabulário padrão de cinco papéis. Ver `docs/agents/triage-labels.md`.

### Domain docs

Single-context. Ver `docs/agents/domain.md`.
