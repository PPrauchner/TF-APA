# Reinícios e calibração da fase 1

A fase 1 guiada por corredores usa oito reinícios paralelos. Cada reinício parte do mesmo piso guloso, recebe uma semente derivada deterministicamente de `wave.seed` e executa a mesma quantidade máxima de iterações. O primeiro usa exatamente a semente configurada, preservando o resultado que a fase 1 de um único reinício já produzia.

Os resultados são combinados pela ordem fixa dos reinícios, de 0 a 7. Um candidato só substitui o melhor quando é factível e melhora estritamente o objetivo. Assim, o agendamento das threads não escolhe a solução final e a fase com oito reinícios não fica abaixo do primeiro reinício.

## Calibração

A rodada usou as 20 instâncias de `a` e as três maiores de `b` e `x`, a mesma amostra do ADR 0002. A fase 2 ficou desligada. Foram oito reinícios, 1.000 iterações por reinício e a mesma semente padrão. O arquivo [`fase1-reinicios-calibracao.csv`](../experimentos/fase1-reinicios-calibracao.csv) registra as somas normalizada e bruta.

| Estagnação | Soma normalizada | Soma bruta |
|---|---:|---:|
| 250 | 19,327232 | 3344,402564 |
| 500 | 19,342590 | 3346,202564 |
| 1.000 | 19,342590 | 3346,202564 |

O limiar escolhido é **500**. Ele atinge exatamente o resultado de 1.000 tentativas sem melhora e supera 250, evitando executar a metade final que não alterou a rodada. O custo computacional ficou concentrado justamente nas maiores instâncias de `b` e de `x` (com até 68 mil pedidos e 54 mil itens), que são as que validam a escolha para o orçamento da banca: a estagnação em 500 iterações economiza tempo crítico nessas instâncias grandes sem nenhuma perda de qualidade em relação a 1.000 iterações.

O teto escolhido é **1.000 iterações** por reinício, porque é a maior configuração medida e já contém o limiar escolhido.

O teto de tempo da fase 1 fica em **25%** de `wave.timeLimitSeconds`, que equivale a 150 segundos no limite oficial de 600 segundos. A implementação compartilha esse prazo entre os oito reinícios e preserva a reserva final já configurada. Essa escolha mantém os 75% restantes disponíveis para a fase 2 e para a saída, conforme o PRD.
