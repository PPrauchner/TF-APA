# Grill da adoção do repositório

Data: 2026-11-23.

## Perguntas e respostas

- **Linguagem/abordagem?** O enunciado deixa livre. Decidido: Java 17 + Maven, sobre
  o esqueleto oficial (recomendado por reduzir risco de formato inválido, bater com o
  ambiente de avaliação e ter melhor desempenho que Python puro).
- **git init?** Sim. `.gitignore` ignora `.claude/` e `repo_oficial/` (clone oficial,
  com `.git` próprio, só como referência).
- **Test/Setup command?** Test: none (sem suíte). Setup: `mvn clean package -DskipTests`.
- **Issue tracker?** GitHub (remote ainda não criado). Labels padrão. Single-context.
- **Glossário?** Confirmado: pedido/order, item/item, corredor/aisle, onda/wave,
  limites da onda/wave_lower_bound e wave_upper_bound, instância/instance,
  solução/solution.
- **Restrições?** Formato de saída oficial; limite de tempo; reprodutibilidade por
  semente fixa; instâncias de entrada imutáveis.
- **Limite de tempo?** 600s por instância, como no desafio oficial.
- **Calibragem?** Defaults genéricos; sem camadas de pastas.

## Como ficou decidido

### Restrições do projeto

- Java 17 + Maven; checker em Python 3.8+ (numpy); solver e meta-heurística em aberto.
- Test command: none. Setup command: `mvn clean package -DskipTests`.
- Formato de saída estrito; infactível no checker vale zero na instância.
- 600s por instância.
- Semente fixa no código do grupo (o desafio oficial não fornece seed, por ser
  multithread).
- Nunca editar os arquivos de instância do repositório oficial.

### Calibragem de trabalho

- Quebra de trabalho: valem os defaults genéricos.
- Camadas: o projeto não é organizado em camadas; vale um domínio por commit.
