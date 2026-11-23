# Contexto: Separação de Pedidos por Ondas

Problema do desafio Mercado Livre / SBPO 2025: escolher quais pedidos entram numa
onda e quais corredores o separador visita para atendê-los, maximizando a
eficiência da separação.

## Glossário

| Termo (pt-BR) | Identificador | Definição |
|---|---|---|
| Pedido | `order` | Mapa item → quantidade pedida. Entra inteiro na onda ou não entra. |
| Item | `item` | Produto identificado por índice, presente em pedidos e corredores. |
| Corredor | `aisle` | Mapa item → quantidade disponível em estoque. |
| Onda | `wave` | Conjunto de pedidos escolhidos, separados juntos. |
| Limites da onda | `wave_lower_bound`, `wave_upper_bound` | Faixa permitida para o total de unidades da onda (LB e UB). |
| Instância | `instance` | Arquivo de entrada: pedidos, corredores e limites. |
| Solução | `solution` | Pedidos escolhidos e corredores visitados, no formato de saída oficial. |
| Valor objetivo | `objective` | Total de unidades da onda dividido pelo número de corredores visitados. |
| Melhor conhecido | `best_known` | Maior valor objetivo registrado para a instância em `best_objectives.csv`. |
| Razão normalizada | `normalized_ratio` | Valor objetivo da solução dividido pelo melhor conhecido da instância; a soma dessas razões nas 50 instâncias é a medida de desempenho do grupo. |

## Regras do problema

- Factível quando o total de unidades da onda está entre LB e UB **e**, para cada
  item, a soma pedida na onda não excede a soma disponível nos corredores visitados.
- Objetivo: maximizar `total de unidades da onda / número de corredores visitados`.
- Solução infactível no checker oficial vale zero na instância.

## Fronteiras

- Unidade de um **pedido** é o item com quantidade; **unidades da onda** é a soma
  das quantidades de todos os itens de todos os pedidos escolhidos, não o número de
  pedidos.
- **Corredor visitado** é o que está na solução; ter estoque de um item não obriga a
  visita.
