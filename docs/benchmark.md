# Benchmark oficial distribuído

Como rodar as 50 instâncias dividindo o trabalho entre as máquinas do grupo, com
`scripts/run_benchmark.py`. Em série, uma máquina levaria 50 × 605 s ≈ 8,4 h.

## Por que não o `run_challenge.py`

O runner oficial continua valendo para uma conferência rápida numa pasta, mas não serve
para a rodada oficial:

- roda a pasta inteira de uma vez, sem como escolher um subconjunto por máquina;
- usa o comando `timeout` (ou `gtimeout` no macOS), que não existe no Windows;
- chama `mvn clean package` antes de rodar, o que recompila o commit que deveria estar
  congelado;
- aborta a rodada inteira no primeiro timeout, perdendo as instâncias seguintes;
- grava todas as soluções numa pasta só, e os nomes se repetem entre `a`, `b` e `x`.

## Condições mínimas de cada máquina

Antes de começar, em **toda** máquina que vai rodar:

- **Na tomada.** Nada de bateria: a maioria dos notebooks reduz o clock da CPU.
- **Plano de energia em alto desempenho.** No Windows, `Painel de Controle → Opções de
  Energia`; no Linux, o governor em `performance`.
- **Sem suspensão nem hibernação**, e sem desligar a tela por inatividade. Uma suspensão
  no meio de uma instância invalida o tempo dela.
- **≥ ~12 GB de RAM livre.** O solver roda com `-Xmx12g` por padrão (a fase 2 abre uma JVM
  filha). Com menos RAM livre, baixe o teto com `--xmx`, e registre isso.
- **Nada mais pesado rodando**: navegador com muitas abas, IDE compilando, jogo, backup
  em nuvem, antivírus em varredura completa.
- **Uma instância por vez.** O runner garante isso; não abra duas cópias dele na mesma
  máquina.
- **Mesmo commit em todas as máquinas**, o commit com tag da issue #14. O hash vai no log
  e no `runs.csv` de cada execução, com o sufixo `-dirty` se a árvore de trabalho estiver
  alterada — uma rodada oficial não deve ter `-dirty`.
- **Jar já compilado**: `mvn clean package -DskipTests`.

## Como dividir as instâncias

Cada máquina roda o mesmo comando, mudando só o `k` de `--shard k/n`:

```
# máquina 1 de 3
python scripts/run_benchmark.py --shard 1/3

# máquina 2 de 3
python scripts/run_benchmark.py --shard 2/3

# máquina 3 de 3
python scripts/run_benchmark.py --shard 3/3
```

O corte é intercalado (a k-ésima instância, depois a k+n-ésima, e assim por diante), não
em blocos: assim cada máquina recebe uma mistura de `a`, `b` e `x`, que têm tamanhos bem
diferentes. Com `n = 3` dá 17 + 17 + 16 instâncias, cerca de 2,9 h por máquina.

Outras seleções:

```
# só um dataset
python scripts/run_benchmark.py --datasets a

# instâncias específicas
python scripts/run_benchmark.py --instances datasets/b/instance_0004.txt

# ver o que seria rodado, sem rodar
python scripts/run_benchmark.py --shard 1/3 --dry-run

# retomar uma rodada interrompida, sem repetir o que já tem solução
python scripts/run_benchmark.py --shard 1/3 --skip-existing
```

Opções úteis: `--machine NOME` (por padrão o hostname, que é o que vai no registro),
`--xmx 8g`, `--java-opt=-Dwave.phaseTwo=off`, `--timeout 605`, `--jar`, `--out`.

Dois detalhes de uso:

- `--instances` e `--datasets` não se combinam: o runner recusa o comando, em vez de ignorar
  um dos dois em silêncio.
- `--skip-existing` olha só se o arquivo `.txt` está lá, **não** como aquela execução
  terminou. Uma instância que saiu em `timeout` ou `failed` com solução parcial não é
  repetida. Para refazer uma delas, apague o `.txt` dela antes.

## O que fica gravado

```
solucoes/
├── a/instance_0001.txt     solução, no formato oficial
├── a/instance_0001.log     cabeçalho + saída do solver daquela instância
├── b/instance_0001.txt     mesmo nome de arquivo, outra pasta: por isso o dataset na pasta
├── x/…
└── runs.csv                uma linha por execução
```

O `.log` traz instância, máquina, commit, comando, limite de tempo, horário de início, a
saída do solver (que inclui o log por execução: semente, configuração, tempo e objetivo de
cada fase) e, no fim, `status`, `exit_code`, `seconds` e `solution_written`.

O `runs.csv` tem as colunas `started_at`, `dataset`, `instance`, `machine`, `commit`,
`status`, `exit_code`, `seconds`, `solution`, `log`. Ele é apendado, então as rodadas de
máquinas diferentes podem ser concatenadas num arquivo só.

### Status possíveis

| `status` | O que aconteceu |
|---|---|
| `ok` | O solver terminou sozinho, com solução gravada. |
| `timeout` | Bateu o limite e foi morto, com a árvore de processos (a JVM filha da fase 2 incluída). A melhor solução até ali continua no disco, porque o solver grava a cada melhoria — é um resultado válido. |
| `failed` | O solver saiu com código diferente de zero. Ver o `.log`. |
| `no_solution` | Saiu com zero, mas não deixou arquivo de solução. Ver o `.log`. |

Antes de cada execução o runner **apaga a solução anterior** daquela instância, para que um
arquivo sobrado de outra rodada nunca passe por resultado desta.

O runner sai com código 0 quando toda instância selecionada deixou solução e nenhuma falhou,
1 quando alguma não deixou solução ou saiu em `failed` — listando quais, porque uma solução
de execução `failed` pode estar parcial — e 2 em erro de uso.

Ctrl+C sai com 130, mesmo que alguma instância anterior tenha dado problema: uma rodada
interrompida não é uma rodada concluída. O solver em curso e a JVM filha dele são mortos
junto, e a solução pela metade daquela instância é **descartada** — ela não gera linha no
`runs.csv`, então uma retomada a roda de novo.

## Depois de rodar

Validar cada pasta com o checker oficial, que é o que decide a nota:

```
python scripts/validate_solutions.py datasets/a solucoes/a
python scripts/validate_solutions.py datasets/b solucoes/b
python scripts/validate_solutions.py datasets/x solucoes/x
```

Depois disso, juntar os `solucoes/` e os `runs.csv` das máquinas num commit só (issue #14).
Mudança de código depois da tag exige re-rodar as instâncias afetadas.

## Rodada oficial `benchmark-v1`

- **Commit:** `db81e9d` (tag `benchmark-v1`), máquina `LOQ-Pietro`, conforme o `runs.csv`.
- **JDK:** Java HotSpot 25 (`25+37-LTS`), o `java` do PATH da máquina — não o Java 17 do
  projeto. O cabeçalho dos `.log` registra só `java: java`; os avisos de
  `sun.misc.Unsafe` e de `System::loadLibrary` nos logs são do JDK 24+.
- **Validação:** a saída do `scripts/validate_solutions.py` nas três pastas, 50/50
  factíveis, está em `solucoes/validacao.txt`.
