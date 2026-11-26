# OR-Tools nos dois sistemas (#11)

Verificação de que o OR-Tools 9.11 compila e roda em Windows e Linux, pelo jar do
`mvn clean package -DskipTests` (maven-shade-plugin, nativas dos dois sistemas dentro do jar).

## Ambientes

| | Windows | Linux |
|---|---|---|
| Sistema | Windows 11 | Ubuntu no WSL2 (kernel 6.18) |
| JDK | 25 (o `java` do PATH) | OpenJDK 17.0.21 |
| Maven | 3.x (scoop) | 3.9.12 |

O projeto declara Java 17; o Windows rodou com um JDK mais novo, e o build e a execução
funcionaram assim mesmo. O Linux usou uma cópia do projeto no sistema de arquivos do WSL,
não `/mnt/c`, para não misturar o `target/`.

## Resultado

| | Windows | Linux |
|---|---|---|
| `mvn clean package -DskipTests` | ok, 19 s | ok, 36 s |
| Tamanho do jar | 88 794 662 bytes | 88 794 544 bytes |
| Nativas carregadas (`Loader`) | sim | sim |
| Fase 2 em `a/instance_0001` | converge em 1 iteração (λ = 45/3, ótimo em 22 ms) | idem (18 ms) |
| Modelo montado em | 317 ms | 355 ms |
| Solução final | 45/3 = 15,0 (mantém a fase 1) | idem |

Rodada com `-Dwave.timeLimitSeconds=60 -Dwave.reserveSeconds=5`. Nos dois sistemas o processo
filho subiu, montou o modelo, resolveu e saiu com código 0; o pai manteve a solução da fase 1,
que já era ótima.

## Avisos

- O Windows com JDK 25 imprime avisos de `System::loadLibrary` e de `sun.misc.Unsafe`
  (protobuf, guice). São avisos, não afetam o resultado. Com `--enable-native-access=ALL-UNNAMED`
  o primeiro some.
- Esta verificação mostra que a mecânica funciona, não que a fase 2 ganha da fase 1. O ganho
  por instância fica para a comparação registrada à parte.
