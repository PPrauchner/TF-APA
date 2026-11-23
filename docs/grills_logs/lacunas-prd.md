# Grill das lacunas do PRD

Início: 2026-11-23 19:45.

## Sessão — 2026-11-23 19:45

Contexto: análise do PRD, do log `implementacao-prd.md` e dos PDFs oficiais encontrou
lacunas. Achado principal: o PRD erra a escala das instâncias (maior: 68.064 pedidos,
54.106 itens, 483 corredores; corredores ≤ 483 em todas as 50). O usuário pediu que só
se pergunte o que realmente depende dele; o resto é decidido por recomendação e
registrado.

**P:** A banca só confere os arquivos de solução com o `checker.py` (a) ou também
recompila e roda o código com 600 s (b)?

**R:** O usuário não sabe e vai perguntar ao professor. Planejar para (b): os arquivos
entregues são o que o jar produz em 600 s; tempo extra, se (a) for confirmado, é só bônus.

**Decididos sem pergunta (vetáveis):** testes pesados fora do `mvn clean package`
(perfil Maven); limite de tamanho do modelo na fase 2, definido por medição; formulação
e escalonamento do λ como detalhe de implementação; fase 1 com 8 threads em reinícios
independentes, sementes próprias e combinação em ordem fixa; saída gravada de forma
atômica; objetivos comparados por fração inteira, onda com ≥1 pedido e ≥1 corredor;
costura de injeção de falha para testar o fallback; PRD com a escala correta das
instâncias e glossário com os termos novos.
