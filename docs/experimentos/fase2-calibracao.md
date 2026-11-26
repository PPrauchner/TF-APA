# Calibração da fase 2 (#11)

Duas instâncias grandes, `b/instance_0011` (45 112 pedidos) e `x/instance_0014` (68 064 pedidos,
a maior das 50 em número de pedidos), com o orçamento oficial de 600 s, a semente padrão e a fase 1
aisles. Logs do filho em [`fase2-calibracao/`](fase2-calibracao/). Máquina com 15,7 GB de RAM,
Windows 11, JDK 25.

## O que foi medido

| | `b/instance_0011` | `x/instance_0014` |
|---|---|---|
| Fase 1 | 2 s, objetivo 169,0 | 4,7 s, objetivo 186,3 |
| Modelo montado em | 0,46 s | 0,5 a 1,2 s |
| Fase 2, objetivo final | 418,5 | 904,3 |
| Término | `completed` | `budget_exhausted` |
| Chamadas do CP-SAT | 4, todas `FEASIBLE` | 4, todas `FEASIBLE` |
| Limite de cada chamada | 290 s, 145 s, 72 s, 71 s | 290 s, 130 s, 64 s, 60 s |

Termos do modelo (pares item-quantidade de pedidos mais corredores): cerca de 272 mil em `b/0011`
e 350 mil em `x/0014`, contra o teto de 5 milhões do código.

### Memória do processo filho (`x/instance_0014`)

Pico por processo, lido do contador do Windows e amostrado a cada 2 s durante os 600 s:

| Processo | Pico de memória física (working set) | Pico de memória comprometida |
|---|---|---|
| Pai (JVM principal) | 251 MB | 376 MB |
| Filho (CP-SAT, `-Xmx4g`) | 4 665 MB | 9 447 MB |

O pico físico somado fica em torno de 4,9 GB, cerca de 31% da RAM da máquina de teste. A memória
comprometida do filho é maior (9,4 GB) porque inclui o heap reservado e a memória nativa do CP-SAT.
Foi medida uma única execução, só no Windows; o Linux não teve a memória medida.

## Leitura

- **O tamanho do modelo não limita.** Na maior instância, a montagem leva cerca de 1 s e o modelo
  usa 7% do teto de termos. O teto de 5 milhões fica como proteção, sem ter sido acionado.
- **O ganho vem das duas primeiras chamadas.** Em `x/0014`, a primeira chamada vai de 186 a 639 e a
  segunda a 904; as chamadas 3 e 4 (cerca de 125 s, mais de 20% do tempo) não melhoram nada. Em
  `b/0011`, a primeira chamada leva a 417,9 e as três seguintes somam +0,6.
- **Nenhuma chamada prova otimalidade nas grandes**, e o objetivo final fica em 0,47 a 0,59 do melhor
  conhecido. O que limita o resultado é a capacidade do solver nessas instâncias, não o modelo
  nem o tempo gasto montando-o.

## Parâmetros mantidos

| Parâmetro | Valor | Onde |
|---|---|---|
| Limite por chamada | 50% do tempo restante, mínimo 0,5 s | `DinkelbachSolver.CALL_SHARE` |
| Tamanho máximo do modelo | 5 000 000 termos | `ChildProcessPhaseTwo.MAX_MODEL_TERMS` |
| Heap do filho | 4 GB | `ChildProcessPhaseTwo.CHILD_HEAP` |

Nenhum deles muda. Os dados mostram que as chamadas finais rendem pouco, mas não que outro valor
renda mais: trocar `CALL_SHARE` ou reservar o tempo de outra forma exigiria um experimento próprio, e
o ganho possível (as chamadas 3 e 4) é pequeno diante do que a fase 2 já entrega.

## Limites desta calibração

- Uma instância de cada dataset grande e uma execução cada, sem repetição; o CP-SAT com 8 workers não
  é bit-a-bit reprodutível, então os objetivos finais podem variar entre execuções (a repetição de
  `x/0014` deu 904,3 duas vezes, e o tempo de montagem variou de 0,5 a 1,2 s).
- Memória medida só no Windows e só em `x/0014`. A máquina da banca pode ter menos de 15,7 GB, e
  o limiar de RAM em que o filho morre não foi medido. Se ele morrer por falta de memória, o pai
  mantém a solução da fase 1 (ADR 0001).
