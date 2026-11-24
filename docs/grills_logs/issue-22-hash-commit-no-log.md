# Grill da issue #22 — hash do commit no log

Data: 2026-11-23. Origem: triagem das issues #21 e #22 (achados do PR #19).

## Perguntas e respostas

- **O `run_challenge.py` pode gravar o hash?** Não. É o script oficial e não se
  altera (CLAUDE.md, §4). Ele já roda `mvn clean package` e depois o jar com
  `cwd` na pasta do `pom.xml`. Sobra gravar o hash no build, pelo `pom.xml`.
- **O regulamento (§4) permite mexer no `pom.xml` além de dependências?** O texto do §4
  não está em `docs/enunciado.md`. Decidido: assumir que é permitido. O `pom.xml`
  já tem plugins customizados (surefire, jar, shade). Se o regulamento disser o
  contrário, a decisão precisa ser refeita.
- **Qual mecanismo?** `git-commit-id-maven-plugin`, gerando `git.properties` no jar,
  com `failOnNoGitDirectory=false` e `failOnUnableToExtractRepoInfo=false` para o
  build passar sem git. Descartados: `exec-maven-plugin` com `git rev-parse` (frágil
  sem git) e `buildnumber-maven-plugin` com filtragem de recursos (dois mecanismos
  para o mesmo resultado).
- **O que o log grava sem hash?** Mensagem explícita, no lugar de `unknown`
  (ex.: `commit: unavailable (jar built without a git repository)`).
- **E com árvore suja?** Grava `commit: <hash> (dirty)` quando houver alteração não
  commitada, pois hash sem as alterações não reproduz o resultado na banca.

## Como ficou decidido

- O `pom.xml` ganha o `git-commit-id-maven-plugin`; o `RunLog` lê `git.properties`
  do classpath e deixa de rodar `git` em tempo de execução (some o `ProcessBuilder`
  e o timeout de 5 s).
- Sem hash: mensagem explícita no log. Árvore suja: sufixo `(dirty)`.
- Testes: caso com hash, caso sem `git.properties` e caso `dirty`.
- Sem termo novo no glossário e sem ADR: a decisão é reversível e de baixo custo.
