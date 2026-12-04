# Grill — issue #32: destino do `OrderPhaseOne`

Início: 2026-11-25 15:53

## Sessão — 2026-11-25 15:53

**P:** A comparação (a) × (b) vai aparecer na apresentação ou no relatório, ou fica só como registro interno no ADR?
**R:** Vai nos dois (apresentação e relatório). Recomendação do agente: manter `OrderPhaseOne`, pela reprodutibilidade.

**P:** Onde documentar como reproduzir a comparação: nota no ADR 0002 (a) ou arquivo `docs/experimentos/fase1-a-x-b.md` apontado pelo ADR (b)?
**R:** (b).

**P:** O `.md` só documenta o comando (a) ou comprova a reprodutibilidade (b)? (Medição: `a/instance_0001` roda em ~0,1 s e bate com o CSV: corredores 15,0, pedidos 9,2. O jar de `target/` estava defasado; usar `mvn clean package`.)
**R:** (b), comprovar um subconjunto. Não rodar as 20 de `a` agora; o subconjunto e a rodada ficam delegados à issue.

## Decisão

- Manter `OrderPhaseOne` e `wave.phaseOne=orders` como alternativa de pesquisa.
- Criar `docs/experimentos/fase1-a-x-b.md` (molde: `fase2-ortools-so.md`): comando exato, parâmetros da rodada, ambiente, subconjunto reproduzido e o que ficou sem comprovar. O ADR 0002 ganha uma linha apontando para ele.
