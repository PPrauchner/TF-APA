# Manter a fase 2

A fase 2 (Dinkelbach com OR-Tools CP-SAT em processo filho) **fica**. A porta de decisão prevista no PRD passou: o OR-Tools compila e roda nos dois sistemas, e o ganho sobre a fase 1 foi demonstrado. Isso fecha a condição que o ADR 0001 deixou aberta, de que a fase 2 só entra se mostrar ganho.

## Como decidimos

**Mecânica.** O jar do `mvn clean package -DskipTests` carrega as nativas e a fase 2 roda e converge em Windows 11 (JDK 25) e Ubuntu no WSL2 (JDK 17). Detalhes em [`fase2-ortools-so.md`](../experimentos/fase2-ortools-so.md).

**Ganho.** Cada instância rodou duas vezes, com a fase 2 desligada e ligada, mesma semente, fase 1 por corredores e 600 s, sobre as mesmas 26 instâncias do ADR 0002 (as 20 de `a` e as três maiores de `b` e de `x`). Resultados em [`fase1-x-fase2.csv`](../experimentos/fase1-x-fase2.csv), gerados por `PhaseTwoExperiment`.

A regra, implementada em `PhaseTwoComparison`: manter a fase 2 se ela melhorar ao menos uma instância de `a` e ao menos uma de `b` ou `x`, sem piorar nenhuma; do contrário, cortar. Esse critério foi nossa escolha, porque o PRD não define o que é "ganho demonstrado". Exigir ganho nas grandes tem um motivo: é lá que a fase 1 está longe do melhor conhecido.

## Resultado

| Grupo | Instâncias | Melhoradas | Soma normalizada, fase 1 | Soma normalizada, fase 2 |
|---|---|---|---|---|
| `a` | 20 | 14 | 17,73 | 19,86 |
| `b` (maiores) | 3 | 3 | 0,60 | 1,64 |
| `x` (maiores) | 3 | 3 | 0,49 | 1,54 |
| **Total** | **26** | **20** | **18,82** | **23,04** |

Nenhuma instância piorou, e o veredito do `PhaseTwoComparison` é `KEEP`. Em `a`, a fase 2 chega ao melhor conhecido em 13 das 14 que melhora. Nas grandes, sobe de cerca de 0,2 para cerca de 0,5 do melhor conhecido: o ganho é grande, mas elas seguem longe do melhor.

## Calibração

Medida em `b/0011` e `x/0014` (a maior das 50), registrada em [`fase2-calibracao.md`](../experimentos/fase2-calibracao.md). Os parâmetros ficam como estão:

- **Limite por chamada:** 50% do tempo restante (`DinkelbachSolver.CALL_SHARE`). As duas primeiras chamadas concentram o ganho; as seguintes rendem pouco, mas não há evidência de que outro valor renda mais.
- **Tamanho máximo do modelo:** 5 milhões de termos (`ChildProcessPhaseTwo.MAX_MODEL_TERMS`). A maior instância usa 7% disso e monta o modelo em cerca de 1 s, então o teto é só proteção.
- **Memória do filho:** pico de 4,7 GB físicos e 9,4 GB comprometidos em `x/0014`, com `-Xmx4g`.

## Consequências

- A fase 2 segue na entrega e o `CLAUDE.md` já a trata como dependência decidida; nenhum documento precisa mudar por causa do veredito.
- Limites da evidência: execução única por instância (o CP-SAT com 8 workers não é bit-a-bit reprodutível), memória medida só no Windows e só em uma instância, e o limiar de RAM em que o filho morre não foi medido. Se ele morrer, o pai mantém a fase 1 (ADR 0001), então o risco é perder o ganho, não a solução.
- O resultado nas instâncias grandes (0,4 a 0,6 do melhor conhecido) é o que a apresentação deve mostrar sobre o limite do solver nessas instâncias.
