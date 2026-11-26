## Problem Statement

O grupo precisa entregar, na disciplina de Análise e Projeto de Algoritmos, um algoritmo
para o Problema de Separação de Pedidos por Ondas do desafio Mercado Livre / SBPO 2025:
escolher uma **onda** (conjunto de pedidos) e os **corredores** a visitar, de modo a
maximizar o **valor objetivo** (unidades da onda ÷ corredores visitados), com o total de
unidades da onda entre LB e UB e estoque suficiente nos corredores visitados.

Hoje o esqueleto oficial devolve `null`: não há solução alguma, e uma solução infactível
ou fora do formato vale zero na instância. A nota da solução é competitiva e
proporcional à melhor da turma, então o grupo precisa de soluções **factíveis em todas as
50 instâncias** e com a maior **razão normalizada** possível, dentro de 600 s por
instância e de um ambiente de avaliação com 8 vCPUs, 16 GB e Linux. A apresentação (10 a 20
minutos, com pelo menos 5 só de formulação do problema) exige ainda explicar o
problema e comparar os resultados com os valores de referência oficiais.

## Solution

Um programa Java 17 (sobre o template oficial) que, para cada instância, produz sempre
uma solução válida e a melhora em duas fases (ver ADR 0001):

- **Fase 1 — heurística em Java puro**, determinística (semente fixa, estagnação medida
  em iterações). Grava a melhor solução a cada melhora e garante um resultado válido em
  segundos.
- **Fase 2 — Dinkelbach com OR-Tools CP-SAT 9.11**, partindo da solução da fase 1. Só pode
  melhorá-la; qualquer falha do solver mantém a solução da fase 1.

O grupo também entrega as 50 soluções validadas pelo checker oficial, uma tabela de
resultados contra o **melhor conhecido** (soma normalizada e soma bruta) e os insumos
para a apresentação, incluindo os slides em HTML.

## User Stories

1. Como membro do grupo, quero que o programa leia qualquer instância de `a`, `b` e `x`, para resolver as 50 sem tratamento manual.
2. Como membro do grupo, quero que o executável aceite `<entrada> <saída>` e escreva o arquivo no formato oficial, para que nenhuma solução seja zerada por formato.
3. Como membro do grupo, quero que sempre exista um arquivo de saída válido, mesmo se o tempo estourar ou o solver falhar, para nunca receber zero por "sem resultado".
4. Como membro do grupo, quero um validador interno de factibilidade e de valor objetivo, para checar cada candidata sem chamar o Python.
5. Como membro do grupo, quero que o validador interno concorde com o `checker.py` oficial em toda solução gerada, para que o checker seja a verdade final.
6. Como membro do grupo, quero uma solução gulosa trivial válida em todas as instâncias, para ter um piso entregável antes de qualquer sofisticação.
7. Como membro do grupo, quero uma heurística da fase 1 guiada pelos corredores, para avaliar essa representação.
8. Como membro do grupo, quero uma heurística da fase 1 guiada pelos pedidos, para avaliar essa representação.
9. Como membro do grupo, quero comparar as duas representações com a mesma semente, o mesmo orçamento em iterações e as mesmas instâncias, para decidir por medição e não por palpite.
10. Como membro do grupo, quero que a comparação inclua todas as instâncias de `a` e uma amostra de `b` e `x` com as maiores (até 68 mil pedidos e 54 mil itens), para que o desempenho em escala conte.
11. Como membro do grupo, quero que a escolha entre as duas use a soma normalizada e desempate pela mais simples, para ter um critério claro e prazo para decidir.
12. Como membro do grupo, quero poder manter as duas na fase 1 se forem complementares, para não descartar ganho real.
13. Como membro do grupo, quero que a fase 1 seja determinística com semente fixa, para reproduzir o resultado na banca.
14. Como membro do grupo, quero que a estagnação da fase 1 seja medida em iterações e não em segundos, para que o resultado não dependa da velocidade da máquina.
15. Como membro do grupo, quero que a fase 1 grave a melhor solução a cada melhora, para sobreviver a um corte súbito.
16. Como membro do grupo, quero um teto de ~25–30% do tempo para a fase 1, para que a fase 2 tenha tempo útil nas instâncias grandes.
17. Como membro do grupo, quero que a fase 2 modele o problema por Dinkelbach, para maximizar a razão unidades ÷ corredores com um MIP linear.
18. Como membro do grupo, quero que a fase 2 parta do objetivo da fase 1 como λ inicial e use a solução como dica, para começar do melhor ponto conhecido.
19. Como membro do grupo, quero que cada chamada do solver tenha limite de tempo proporcional ao restante, para nunca ultrapassar os 600 s.
20. Como membro do grupo, quero reservar os últimos ~15 s só para gravar e sair, para não perder a solução por corte do `timeout`.
21. Como membro do grupo, quero que exceção, falta de memória ou biblioteca nativa ausente na fase 2 mantenham a solução da fase 1, para que o solver nunca zere uma instância.
22. Como membro do grupo, quero que a fase 2 só substitua a solução quando o novo valor objetivo for estritamente maior e factível, para nunca piorar o resultado.
23. Como membro do grupo, quero usar o CP-SAT com 8 workers e semente fixa, para aproveitar os 8 vCPUs do ambiente de avaliação.
24. Como membro do grupo, quero que a construção do modelo respeite memória e tempo nas instâncias grandes, para não gastar a fase 2 inteira só montando o modelo.
25. Como membro do grupo, quero calibrar o limiar de estagnação, o teto da fase 1, a reserva final e o limite por chamada do solver por experimento, para não fixar números no escuro.
26. Como membro do grupo, quero um log por execução com semente, tempo por fase, valor objetivo ao fim de cada fase e motivo de término, para defender cada resultado.
27. Como membro do grupo, quero que o `pom.xml` compile com `--release 17` mesmo em um JDK mais novo, para que o build no ambiente de avaliação seja idêntico ao local.
28. Como membro do grupo, quero que o `pom.xml` inclua OR-Tools 9.11 com os nativos de Windows e de Linux e JUnit 5 em escopo de teste, para desenvolver no Windows e avaliar no Linux.
29. Como membro do grupo, quero rodar o benchmark completo distribuído entre máquinas, para fechar as 50 instâncias sem passar 8 horas em série.
30. Como membro do grupo, quero uma pasta de soluções versionada com as 50, todas aprovadas pelo checker, para entregá-las e reproduzir a conferência.
31. Como membro do grupo, quero um script que valide todas as soluções contra o checker e liste infactíveis, para detectar zero antes da entrega.
32. Como membro do grupo, quero uma tabela com objetivo, melhor conhecido e razão normalizada por instância, mais a soma normalizada e a soma bruta, para comparar com a referência oficial.
33. Como membro do grupo, quero a comparação fase 1 × fase 2 por instância, para mostrar na apresentação o que o solver acrescenta.
34. Como membro do grupo, quero a comparação (a) × (b) registrada, para justificar a escolha da representação.
35. Como membro do grupo, quero os slides em HTML com 10 a 20 minutos no total, dos quais pelo menos 5 só de formulação do problema, para cumprir o tempo da disciplina.
36. Como membro do grupo, quero que os slides usem os resultados reais da tabela, para a banca ver a comparação contra os valores oficiais.
36a. Como membro do grupo, quero slides com muitas figuras e gráficos e linguagem em alto nível, sem formalismos que eu não domine, para cumprir o que a disciplina pede da apresentação.
37. Como membro do grupo, quero conseguir justificar cada bloco essencial do código e cada decisão matemática, para responder à banca.
38. Como avaliador, quero rodar `mvn clean package` e depois o jar com duas entradas e obter uma solução válida, para conferir a entrega sem passos extras.
39. Como avaliador, quero conferir qualquer solução com `python checker.py`, para validar sem depender do código do grupo.
40. Como membro do grupo, quero que as instâncias de `datasets/` permaneçam intocadas, para a comparação ser justa.
41. Como membro do grupo, quero que o `Test command` do projeto seja `mvn test`, para que a suíte rode antes de cada commit.

## Implementation Decisions

- **Estrutura.** A raiz do repositório é o template oficial copiado sem alterar a estrutura; a lógica de resolução vai em `ChallengeSolver` e classes auxiliares novas; `Challenge.java` muda só para receber o caminho de saída e gravar de forma atômica, mantendo `<entrada> <saída>`. O `pom.xml` muda apenas para OR-Tools e JUnit. Java 17, compilado com `--release 17`.
- **Núcleo comum.** Módulo de instância (estrutura indexada por item/pedido/corredor, eficiente para até 68 mil pedidos, 54 mil itens e 483 corredores, que é o máximo nas 50 instâncias), avaliador de solução (factibilidade e valor objetivo, equivalente ao checker oficial) e gravação de saída sempre garantida. As duas estratégias da fase 1 e a fase 2 dependem só desse núcleo.
- **Fase 1.** Duas representações candidatas sobre o mesmo núcleo: guiada pelos corredores (estado = conjunto de corredores; os pedidos saem de uma mochila multidimensional gulosa com reparo; movimentos de adicionar, remover e trocar corredor) e guiada pelos pedidos (estado = conjunto de pedidos; os corredores saem de um cobrimento de conjuntos guloso; movimentos de adicionar, remover e trocar pedido). **A escolha foi resolvida por experimento (US 9–12) em favor dos corredores**, ver [ADR 0002](adr/0002-fase-1-guiada-por-corredores.md). Há um guloso trivial prévio como piso.
- **Determinismo.** `SplittableRandom` com semente fixa; estagnação contada em iterações. A fase 1 usa as 8 threads em reinícios independentes, cada um com semente própria, e combina os resultados em ordem fixa (ver [ADR 0003](adr/0003-reinicios-e-calibracao-da-fase-1.md)).
- **Avaliação (b).** Planeja-se para a banca re-executar o código com 600 s; os arquivos entregues são o que o jar produz nesse limite. Tempo extra só entra como bônus, se o professor confirmar que a banca confere apenas os arquivos (pergunta pendente com o professor).
- **Build.** Os testes pesados (ponta a ponta, que depende de Python e do `checker.py`) ficam fora do `mvn clean package`, num perfil Maven próprio, para o build do avaliador nunca falhar por teste.
- **Saída segura.** Gravação atômica (arquivo temporário e renomear). Onda sempre com ao menos 1 pedido e 1 corredor (a instância `a-0002` tem LB=0). Objetivos comparados por fração inteira (`unidades·corredores`), sem ponto flutuante.
- **Tamanho do modelo da fase 2.** Acima de um limite, medido por experimento, a fase 2 mantém a fase 1 ou usa um modelo restrito. A memória nativa do CP-SAT fica fora do heap, e sua falta mata o processo e não é capturável; por isso a solução da fase 1 já está gravada antes da fase 2 começar.
- **Teste do fallback.** A fase 2 entra por uma costura que permite injetar falha nos testes.
- **Fase 2 em processo filho.** A JVM principal grava a fase 1, lança o filho com `-Xmx` e `java.library.path` próprios e, se ele falhar ou morrer (inclusive por falta de memória nativa), sai com código 0 mantendo a fase 1. O filho recebe um prazo absoluto do pai.
- **Fase 2.** Dinkelbach sobre CP-SAT 9.11, encerrando quando converge: para λ fixo, maximiza unidades − λ·corredores; itera até convergir ou esgotar o tempo. λ inicial = objetivo da fase 1, solução como dica. 8 workers e semente fixa; não bit-a-bit reproduzível, e só substitui a solução se o novo valor for estritamente maior e factível.
- **Transição por estagnação com piso de segurança.** Fase 1 até estagnar (limiar de 500 iterações) ou teto de 25% de 600 s (ver [ADR 0003](adr/0003-reinicios-e-calibracao-da-fase-1.md)); fase 2 com limite por chamada proporcional ao restante; nada novo nos últimos ~15 s; qualquer falha do solver mantém a fase 1. Os números exatos são calibrados por experimento.
- **Medida de desempenho.** Soma normalizada nas 50 instâncias (razão normalizada = valor objetivo ÷ melhor conhecido, de `best_objectives.csv`); soma bruta também relatada. A soma bruta é dominada por `b` e `x`; a normalizada dá peso igual a cada instância.
- **Orçamento de tempo.** Medido desde o início do processo (JVM incluída), não do `StopWatch`.
- **Parametrização.** Propriedades de sistema `-Dwave.*` (orçamento de tempo, semente, representação da fase 1, estado da fase 2 com injeção de falha), com o valor oficial como padrão; o pai as repassa ao filho e o log imprime a configuração efetiva.
- **Critério de decisão.** A soma normalizada decide; a bruta desempata e sinaliza regressão (mudança que melhora a normalizada e piora a bruta além de margem pequena é registrada e discutida). Pergunta pendente ao professor: soma bruta ou normalizada, e quais instâncias contam.
- **Benchmark distribuído.** Uma instância por vez por máquina, `timeout 605s`, uma rodada oficial por instância; condições mínimas (tomada, alto desempenho, sem suspensão, ≥ ~12 GB de RAM livre); runner próprio, não o `run_challenge.py`. A divisão entre máquinas depende do hardware dos colegas, ainda a levantar; a máquina do autor (i5-12450H, 15,7 GB) é o piso de referência. A tabela registra a máquina de cada instância.
- **Congelamento e corte.** O benchmark só roda num commit com tag; mudança posterior exige re-rodar as instâncias afetadas (todas, se tocar o núcleo ou a fase 1); o log guarda o hash do commit. Nunca cortar: núcleo, avaliador, gravação atômica, piso guloso, as 50 soluções validadas, tabela e slides. Ordem de corte: acabamento dos slides, fase 2, segunda representação. O experimento (a) × (b) tem uma rodada; inconclusivo vale a mais simples.
- **Entregáveis.** Código; pasta `solucoes/{a,b,x}/` versionada com as 50 validadas pelo checker (os nomes colidem entre as pastas); tabela de resultados; slides em HTML como última issue da fila.
- **Fronteiras de escopo de decisão.** Sem datas e sem responsáveis neste PRD: a ordem é por dependência (núcleo → piso guloso → heurísticas e experimento → fase 2 → benchmark distribuído → tabela → slides), com a fase 2 sujeita a uma porta de decisão (OR-Tools compila e roda nos dois sistemas, e o ganho sobre a fase 1 é demonstrado). **A porta passou e a fase 2 fica**, ver [ADR 0004](adr/0004-manter-a-fase-2.md).

## Testing Decisions

- **Um bom teste** verifica comportamento externo (a solução é factível e tem tal valor), e não movimentos, vizinhanças ou estruturas internas, que mudam durante o experimento.
- **Costuras, da mais alta para a mais baixa** (definidas ao chamar esta skill, conforme combinado):
  1. **Ponta a ponta:** executar o jar com `<instância> <saída>` e validar com `checker.py`. Reflete o que vale nota. Vira o teste de regressão nas 20 instâncias de `a` com tempo curto, exigindo solução factível e objetivo maior ou igual a um piso registrado.
  2. **`ChallengeSolver.solve`:** instância entra, solução sai. Cobre factibilidade, força bruta em instâncias minúsculas (por exemplo, a instância de `a` com 7 pedidos) e o fallback (simular falha da fase 2 e exigir que a solução da fase 1 permaneça). As duas representações da fase 1 entram por esta costura, para comparação sem mudar os testes.
  3. **Avaliador de solução:** testado com o exemplo 5×5×5 do PDF do problema (ótimo 5) e em paridade com o `checker.py`.
- **Prior art:** não há suíte no repositório (o esqueleto oficial só traz `isSolutionFeasible` e `computeObjectiveFunction`, que servem de ponto de partida para o avaliador) e o `checker.py` é a referência de paridade.
- Ferramentas: JUnit 5 (escopo `test`) e `mvn test`. O benchmark completo (50 × 600 s) é manual.

## Out of Scope

- Slides dentro deste PRD: viram uma issue própria, a última da fila.
- Datas, ordem de trabalho por pessoa e divisão de responsabilidades.
- CPLEX (exige instalação manual e licença).
- Linguagens que não sejam Java 17.
- Reprodutibilidade bit-a-bit da fase 2.
- Modificar as instâncias de `datasets/` ou a lógica do `checker.py`.
- Cumprir o formato de submissão do desafio original (repositório público, formulário de inscrição, artigo SBPO): o foco é a disciplina.

## Further Notes

- Referências do problema: `repo_oficial` (ignorado pelo git) traz o regulamento e a descrição em PDF; o ambiente de avaliação é de 8 vCPUs a 3,3 GHz, 16 GB, Linux, com uma única execução por instância, sem seed fornecida e 10 minutos por instância.
- O `Test command` do `project-constraints.md` passa a `mvn test` quando a suíte existir; o `pom.xml` deve fixar `--release 17`, porque a máquina local tem Java 25.
- Decisão registrada em `docs/adr/0001-estrategia-hibrida-em-duas-fases.md`; histórico do grill em `docs/grills_logs/implementacao-prd.md`.
