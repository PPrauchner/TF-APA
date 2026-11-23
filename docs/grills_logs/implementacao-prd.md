# Grill da implementação e do PRD

Início: 2026-11-23 19:10.

## Sessão — 2026-11-23 19:10

Contexto levantado antes das perguntas: `TF` não tem `pom.xml` nem `src/`; o esqueleto
oficial está só em `repo_oficial/` (ignorado pelo git). `ChallengeSolver.solve` retorna
`null`. Instâncias: a (20, pequenas), b (15) e x (15), as maiores com ~11k pedidos e
~7,6k corredores. Máquina: 12 threads, Java 25 instalado (projeto alvo Java 17).

**P:** Onde o código do grupo vai morar (copiar o esqueleto para o `TF`, ou trabalhar
no clone oficial)?

**R:** O usuário pediu para seguir a ideia **original do desafio** (regulamento e
descrição do problema em `repo_oficial/.../docs/pt_*.pdf`), e não a decisão da sessão de
adoção, tomada por IA. O que o regulamento diz (§4): clonar o template; o diretório raiz
tem `checker.py run_challenge.py pom.xml src` e não deve ser alterado em estrutura; só se
preenche `ChallengeSolver.java`; `pom.xml` só muda para CPLEX/OR-Tools; executável aceita
`<entrada> <saída>`; Java 17 (nenhuma outra linguagem). Código do time vive num repo
GitHub próprio e público. Avaliação: 8 vCPUs 3,3 GHz, 16 GB, Linux, 1 execução, sem seed,
600 s.

**P (refeita):** Trazer o template para a raiz do `TF` (checker, runner, pom, src,
datasets, best_objectives.csv), sem alterar conteúdo?

**R:** Sim. Copiado; `CLAUDE.md` atualizado (Estrutura). `repo_oficial/` fica ignorado e
redundante.

**P:** Estratégia algorítmica: (a) Java puro, (b) só solver, (c) híbrido?

**R:** (c) híbrido: heurística gulosa em Java puro primeiro (solução válida garantida),
depois Dinkelbach com OR-Tools CP-SAT usando a heurística como ponto de partida. O
usuário exige que seja **muito bem planejada e testada** e que a segunda parte **entre
no momento certo** (política de transição ainda a decidir).

**P:** Quando a fase 2 (solver) entra?

**R:** Recomendado: transição por estagnação com orçamento fixo e piso de segurança.
Fase 1 (heurística) roda até estagnar, com teto ~25–30% dos 600 s, gravando a melhor
solução a cada melhora. Fase 2 (Dinkelbach/CP-SAT) parte de λ = objetivo da fase 1, com
hint da solução e limite de tempo proporcional ao restante. Nos últimos ~15 s nada novo
começa. Exceção/OOM no solver mantém a solução da fase 1. Valores exatos (X, Y, %)
serão calibrados por experimento.

**P:** Estratégia de testes em quatro camadas (unitários JUnit 5; paridade Java ×
`checker.py`; otimalidade em instâncias minúsculas por força bruta; regressão ponta a
ponta nas 20 instâncias de `a` com tempo curto)? Exige JUnit (escopo test) no `pom.xml`.

**R:** Sim. O foco é a disciplina, não a organização do desafio; alterar o `pom.xml` é
aceitável. `Test command` passa a ser `mvn test`. Benchmark completo (50 × 600 s) fica
manual.

**P:** Escopo da avaliação: quais instâncias contam e como somar?

**R:** Usuário não sabe a regra do professor. Decidido: otimizar as 50 instâncias (a, b,
x) com peso igual (soma normalizada objetivo ÷ melhor conhecido de
`best_objectives.csv`); relatar também a soma bruta. Soluções das 50 versionadas em
`solucoes/`, todas validadas pelo `checker.py`.

**P:** Paralelismo × reprodutibilidade.

**R:** Recomendado. Fase 1 determinística (`SplittableRandom`, semente fixa, estagnação
medida em iterações, não segundos). Fase 2 CP-SAT com 8 workers e `random_seed` fixo,
não bit-a-bit reproduzível, mas só pode melhorar a solução da fase 1. A defesa na banca
vem dos arquivos em `solucoes/` validados pelo checker e de um log por execução (semente
e tempo por fase).

**P:** Representação da solução na fase 1: (a) guiada pelos corredores ou (b) guiada
pelos pedidos?

**R:** Em aberto de propósito. O usuário prefere testar na prática a diferença real, sem
especular. Implementar as duas sobre o núcleo comum (leitura, avaliador, objetivo,
checker) e comparar com a mesma semente, o mesmo orçamento em iterações e as mesmas
instâncias (todas as de `a` + amostra de `b`/`x`, incluindo as maiores), pela soma
normalizada. Empate dentro de margem pequena vai para a mais simples; prazo fixo para
decidir; se complementares, a fase 1 pode rodar as duas e ficar com a melhor.

**P:** Prazo e tamanho do grupo?

**R:** Entrega e apresentação em 2026-11-27 às 18:30 (4 dias depois da sessão). Grupo de
5 pessoas. Consequência: escopo precisa de marcos e de uma porta de corte; o benchmark
completo (50 × 600 s ≈ 8,3 h em série) tem de ser distribuído entre máquinas.

**P:** Aceita o cronograma (marcos por dia, porta de corte da fase 2 em 25/11) e divisão
por pessoa?

**R:** Não se preocupar com prazo nem com responsáveis; só planejar o que deve ser feito.
O PRD ordena o trabalho por dependência e por portas de decisão, sem datas nem donos.

**P:** Escopo do PRD (código, soluções, apresentação) e onde publicar?

**R:** Concordo. PRD cobre código, soluções e apresentação; publicado como issue no
GitHub e com cópia em `docs/prd.md`. Acréscimo: haverá uma issue para os slides, **a
última da fila**, feitos em **HTML**.

**Registrado inline:** `CONTEXT.md` ganhou valor objetivo, melhor conhecido e razão
normalizada; `docs/adr/0001-estrategia-hibrida-em-duas-fases.md` criado.

**P:** Costuras de teste do PRD (ponta a ponta com `checker.py`; `ChallengeSolver.solve`;
avaliador de solução)?

**R:** Adiado: decidir quando a skill `tp` for chamada.

## Como ficou decidido

- Raiz do `TF` = template oficial copiado (regulamento §4); só `ChallengeSolver` leva a
  lógica; `pom.xml` muda para OR-Tools e JUnit. Java 17.
- Estratégia híbrida em duas fases (ADR 0001). Transição por estagnação em iterações,
  teto ~25–30% dos 600 s, reserva final de ~15 s, fallback para a fase 1 em qualquer
  falha do solver. Parâmetros calibrados por experimento.
- Representação da fase 1 (por corredores × por pedidos): em aberto, decidida por
  experimento com mesma régua (semente, iterações, instâncias, soma normalizada).
- Fase 1 determinística; fase 2 CP-SAT com 8 workers e semente, não bit-a-bit.
- Testes: unitários (JUnit 5), paridade com `checker.py`, otimalidade em instâncias
  minúsculas, regressão ponta a ponta em `a`. `Test command` → `mvn test`.
- Desempenho: soma normalizada nas 50 instâncias; soma bruta também relatada.
  `solucoes/` versionada com as 50, validadas pelo checker.
- PRD: código, soluções e insumos de apresentação; issue no GitHub + cópia em
  `docs/prd.md`. Última issue da fila: slides em HTML. Sem datas nem responsáveis.

## PRD publicado

`/tp` chamado: costuras de teste fixadas como propostas (ponta a ponta com checker;
`ChallengeSolver.solve`; avaliador). PRD em `docs/prd.md` e na issue #1
(https://github.com/PPrauchner/TF-APA/issues/1), label `ready-for-agent` (criada).
