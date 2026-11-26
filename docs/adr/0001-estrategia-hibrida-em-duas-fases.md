# Estratégia híbrida em duas fases (heurística, depois solver)

O algoritmo roda em duas fases. A **fase 1** é uma heurística em Java puro, determinística (semente fixa, estagnação medida em iterações), que sempre grava uma solução válida. A **fase 2** é Dinkelbach com OR-Tools CP-SAT 9.11, que parte da solução da fase 1 e só pode melhorá-la. A fase 2 entra quando a fase 1 estagna ou atinge o teto de ~25–30% dos 600 s, e qualquer falha do solver (exceção, falta de memória, biblioteca nativa ausente) mantém a solução da fase 1.

Alternativas descartadas: só heurística (longe do ótimo nas instâncias grandes) e só solver (risco de estourar tempo ou memória na construção do modelo, e de dependência nativa). CPLEX fica de fora por exigir instalação manual e licença. A fase 2 não é bit-a-bit reproduzível (CP-SAT com 8 workers); a defesa do resultado vem das soluções versionadas e do log por execução.

A representação da solução na fase 1 (guiada por corredores ou por pedidos) foi decidida por experimento em favor dos corredores; ver o [ADR 0002](0002-fase-1-guiada-por-corredores.md). Os reinícios paralelos e a calibração de estagnação e teto de tempo estão no [ADR 0003](0003-reinicios-e-calibracao-da-fase-1.md). A manutenção da fase 2, sujeita a demonstrar ganho sobre a fase 1, foi confirmada por experimento; ver o [ADR 0004](0004-manter-a-fase-2.md).
