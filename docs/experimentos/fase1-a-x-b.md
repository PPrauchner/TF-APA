# Fase 1: corredores (a) × pedidos (b) (#8, #32)

Como reproduzir a comparação que decidiu a representação da fase 1 no
[ADR 0002](../adr/0002-fase-1-guiada-por-corredores.md), e a prova de que ela se reproduz.
Os resultados por instância estão em [`fase1-a-x-b.csv`](fase1-a-x-b.csv).

## A opção `wave.phaseOne=orders`

`OrderPhaseOne` (b) continua no código só para pesquisa: é o que permite refazer esta
comparação. A entrega usa `aisles` (a), o padrão de `wave.phaseOne`; ninguém deve passar
`-Dwave.phaseOne=orders` numa rodada oficial.

## Rodada original

| Parâmetro | Valor |
|---|---|
| Commit do código | `64612fb` (o mesmo que versionou o CSV, issue #8) |
| Semente | `20250601` (`WaveConfig.DEFAULT_SEED`) |
| Iterações | 1000 por representação, com estagnação igual a 1000 (sem parada por estagnação) |
| Fase 2 | desligada (`PhaseTwo.OFF`), sem limite de tempo efetivo (1 h) |
| Instâncias | as 20 de `a`, mais `b` 0011, 0013, 0014 e `x` 0012, 0013, 0014 (fixas em `PhaseOneExperiment`) |
| Melhores conhecidos | `best_solutions/best_objectives.csv` |

Comando, na raiz do projeto, depois de `mvn clean package -DskipTests`:

```
java -cp target/ChallengeSBPO2025-1.0.jar org.sbpo2025.challenge.PhaseOneExperiment datasets best_solutions/best_objectives.csv 1000 docs/experimentos/fase1-a-x-b.csv
```

Os argumentos são a pasta de datasets, o CSV de melhores, as iterações e o CSV de saída.
O progresso de cada instância sai no stderr.

**O comando precisa rodar no código de `64612fb`.** Depois dele, a #9 passou a fase 1 para
oito reinícios paralelos (`ParallelPhaseOne.RESTART_COUNT`, fixo), e o mesmo comando na `dev`
dá outro resultado: é o experimento do [ADR 0003](../adr/0003-reinicios-e-calibracao-da-fase-1.md),
não este. Para reproduzir sem tocar no repositório, extraia o código antigo para uma pasta à
parte e aponte para os dados da `dev`, que não mudaram desde `64612fb`:

```
git archive 64612fb pom.xml src | tar -x -C <pasta>
cd <pasta>
mvn clean package -DskipTests
java -cp target/ChallengeSBPO2025-1.0.jar org.sbpo2025.challenge.PhaseOneExperiment <repo>/datasets <repo>/best_solutions/best_objectives.csv 1000 repro.csv
```

## Reprodução (27/11/2026)

| | |
|---|---|
| Máquina | Windows 11, Intel Core i3-1315U (8 threads), 8 GB |
| JDK | Oracle 25 (o projeto compila com `--release 17`) |
| Maven | 3.9.11 |
| Código | `64612fb`, extraído com `git archive` |
| Duração total | 190 s |

**Resultado: as 26 instâncias batem com o CSV versionado**, valor por valor, nos objetivos
das duas representações, nas razões e na linha de resumo (somas e veredito `AISLES`). O
arquivo gerado só difere do versionado no fim de linha (CRLF no checkout do Windows), o que
`diff --strip-trailing-cr` confirma.

| Instância | (a) corredores | (b) pedidos | Bate | Duração (s) |
|---|---:|---:|:-:|---:|
| a/0001 | 15,0 | 9,2 | sim | 0,5 |
| a/0002 | 2,0 | 2,0 | sim | 0,1 |
| a/0003 | 11,25 | 8,0 | sim | 0,1 |
| a/0004 | 3,5 | 3,5 | sim | 0,1 |
| a/0005 | 160,3 | 40,694 | sim | 1,1 |
| a/0006 | 691,0 | 36,717 | sim | 1,8 |
| a/0007 | 370,25 | 29,822 | sim | 1,5 |
| a/0008 | 161,824 | 45,790 | sim | 3,0 |
| a/0009 | 4,231 | 3,968 | sim | 0,2 |
| a/0010 | 15,053 | 6,349 | sim | 2,8 |
| a/0011 | 12,719 | 8,739 | sim | 2,5 |
| a/0012 | 9,0 | 5,407 | sim | 0,3 |
| a/0013 | 76,323 | 13,094 | sim | 6,5 |
| a/0014 | 97,196 | 20,748 | sim | 5,0 |
| a/0015 | 86,05 | 10,917 | sim | 2,9 |
| a/0016 | 82,0 | 9,942 | sim | 0,3 |
| a/0017 | 34,5 | 5,469 | sim | 0,1 |
| a/0018 | 117,2 | 16,972 | sim | 0,3 |
| a/0019 | 202,0 | 12,488 | sim | 0,5 |
| a/0020 | 5,0 | 5,0 | sim | 0,0 |
| b/0011 | 169,035 | 41,344 | sim | 25,6 |
| b/0013 | 165,957 | 41,667 | sim | 20,1 |
| b/0014 | 168,645 | 43,417 | sim | 19,0 |
| x/0012 | 229,286 | 60,693 | sim | 22,9 |
| x/0013 | 222,071 | 59,126 | sim | 22,1 |
| x/0014 | 186,325 | 48,555 | sim | 50,3 |

Os valores estão arredondados aqui; a comparação foi feita com os números completos do CSV.
A duração é a das duas representações somadas, medida pelo intervalo entre as linhas de
progresso, e inclui a leitura do arquivo.

## Limites

- Todas as instâncias da amostra foram reproduzidas; nenhuma ficou de fora. As outras
  instâncias de `b` e de `x` nunca fizeram parte do experimento.
- A reprodução rodou numa única máquina e só no Windows, com JDK 25. Não foi reproduzida no
  Linux nem com JDK 17, e o ambiente e a duração da rodada original não estão registrados.
- A igualdade é de valores com a mesma semente, não de tempo: a duração depende da máquina.
- Isto reproduz a decisão do ADR 0002, não o desempenho atual da fase 1, que tem os oito
  reinícios do ADR 0003.
