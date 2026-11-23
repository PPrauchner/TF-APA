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

## Perguntas decididas sem consulta ao usuário

Cada item abaixo seria uma pergunta do grill, mas tinha uma resposta tecnicamente
dominante, e o usuário pediu para não ser consultado nesses casos. Foram decididas pelo
assistente e aplicadas ao PRD; o usuário pode vetar.

**P:** O `mvn clean package` do avaliador roda os testes. Onde ficam os testes pesados?

**R:** Fora do `package`, num perfil Maven próprio. O teste ponta a ponta depende de
Python, numpy e do `checker.py`; se quebrar no ambiente do avaliador, o jar não é gerado.

**P:** O que a fase 2 faz quando o modelo CP-SAT não cabe (até 68 mil pedidos e 54 mil
itens)?

**R:** Acima de um limite de tamanho, medido por experimento, mantém a solução da fase 1
ou usa um modelo restrito. A memória nativa do CP-SAT fica fora do heap e sua falta mata
o processo sem exceção capturável, por isso a solução da fase 1 já está gravada antes.

**P:** Como formular a fase 2 (λ fracionário, coeficientes inteiros do CP-SAT)?

**R:** Detalhe de implementação, decidido na issue da fase 2. Alternativa registrada: com
no máximo 483 corredores, fixar o número de corredores e maximizar unidades.

**P:** A fase 1 usa as 8 threads?

**R:** Sim: reinícios independentes, cada um com semente própria, resultados combinados
em ordem fixa. Mantém o determinismo e não deixa 7 vCPUs ociosos por 150–180 s.

**P:** Como evitar arquivo de saída truncado se o `timeout` matar o processo?

**R:** Gravação atômica: arquivo temporário e renomear.

**P:** Como tratar a onda vazia (`a-0002` tem LB=0) e a comparação de objetivos?

**R:** Onda com pelo menos 1 pedido e 1 corredor, porque o `checker.py` divide por zero
com 0 corredores. Objetivos comparados por fração inteira (`unidades·corredores`), sem
ponto flutuante.

**P:** Como testar o fallback da fase 2 (US 21)?

**R:** A fase 2 entra por uma costura que permite injetar falha nos testes.

**P:** O glossário cobre o vocabulário novo?

**R:** Não cobria; entraram fase 1, fase 2, Dinkelbach, λ, estagnação e piso guloso.

**Fora do PRD, ainda aberto:** o professor decide se a banca só confere os arquivos de
solução ou re-executa o código. Planejado para a re-execução (b).
