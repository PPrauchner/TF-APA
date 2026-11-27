# Fase 1 guiada por corredores

A fase 1 usa a representação **guiada por corredores** (a): o estado é o conjunto de corredores, e os pedidos saem de uma mochila gulosa com reparo. A representação guiada por pedidos (b) fica fora da fase 1. Isso fecha a questão que o ADR 0001 deixou em aberto.

## Como decidimos

Rodada única, com a mesma semente (`20250601`), 1000 iterações por representação (o padrão do projeto, sem parada por estagnação) e a fase 2 desligada, de modo que só a fase 1 é medida. As instâncias foram as 20 de `a` e as três maiores de `b` (0011, 0013, 0014) e de `x` (0012, 0013, 0014), até 68 mil pedidos e 54 mil itens. Uma solução infactível valeria zero, mas nenhuma apareceu. Os resultados por instância estão em [`docs/experimentos/fase1-a-x-b.csv`](../experimentos/fase1-a-x-b.csv), gerados por `PhaseOneExperiment` (o commit da rodada está no histórico da issue #8). O comando, os parâmetros e a reprodução estão em [`docs/experimentos/fase1-a-x-b.md`](../experimentos/fase1-a-x-b.md).

A regra, implementada em `PhaseOneComparison`: a soma das razões normalizadas (objetivo ÷ melhor conhecido) decide; a soma bruta desempata e sinaliza regressão; se nada decidir, vale a mais simples (pedidos). Duas representações são complementares quando o melhor das duas por instância supera a melhor soma isolada. Todas as comparações usam a tolerância de 1% (por instância na soma normalizada, relativa na bruta). Esse número foi nossa escolha, porque o PRD não define o que é "inconclusivo".

## Resultado

| Grupo | Instâncias | Soma normalizada (a) corredores | Soma normalizada (b) pedidos |
|---|---|---|---|
| `a` | 20 | 17,84 | 7,96 |
| `b` (maiores) | 3 | 0,60 | 0,15 |
| `x` (maiores) | 3 | 0,50 | 0,13 |
| **Total** | **26** | **18,93** | **8,24** |

Soma bruta: 3297,7 (a) contra 589,6 (b). Corredores vence em 23 instâncias e empata em 3 (`a-0002`, `a-0004`, `a-0020`); pedidos não vence em nenhuma. Não há regressão da soma bruta e as representações não são complementares, porque (b) nunca supera (a) para acrescentar algo. O veredito do `PhaseOneComparison` é `AISLES`, sem depender do critério de desempate.

## Consequências

- `wave.phaseOne` mantém `aisles` como padrão. `OrderPhaseOne` fica no código como alternativa selecionável, sem ser usada na entrega.
- A comparação (a) × (b) está pronta para a tabela final e os slides: o CSV traz a razão normalizada por instância.
- Limite da medição: as iterações são iguais, mas não têm o mesmo custo, e a heurística por pedidos tem muito mais estados por iteração nas instâncias grandes. Com mais iterações, (b) poderia diminuir a distância. Não reabrimos a decisão por isso: a diferença é grande (soma 18,93 contra 8,24) e a banca roda a fase 1 com esse mesmo orçamento.
