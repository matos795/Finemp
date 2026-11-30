# Questor — descoberta de saldo/encerramento (#533)

## Objetivo

Esta rodada existe para responder uma pergunta antes de qualquer implementação de Balancete:

> O Questor expõe uma âncora oficial de saldo inicial/final por conta, ou uma superfície oficial a partir da qual essa posição pode ser obtida sem assumir que o histórico importado começa em zero?

## FATO CONFIRMADO

A descoberta C1/C1b já provou:

- `SALDOCTB` contém totais de débito/crédito do dia;
- `SALDOCTBMENSAL` contém totais de débito/crédito do mês;
- `SALDOCTBMENSALHIST` contém totais mensais por histórico;
- esses datasets reconciliaram com `LCTOCTB`;
- nenhuma dessas superfícies provou saldo acumulado, saldo inicial ou saldo final;
- encerramento também não pode ser inferido apenas por 31/12, origem, lote ou código técnico ainda não confirmado.

Portanto, `debitTotal - creditTotal` **não** será chamado de saldo.

## DECISÃO

A #533 será executada em duas fases.

### Fase A — esquema, sem dados contábeis

Executar `questor-balance-discovery.sql`.

A saída contém somente:

- nomes técnicos de tabelas/views/procedures;
- nomes e tipos de colunas;
- índices;
- presença de dimensões como empresa, conta, estabelecimento e tempo.

Não contém valores, descrições, históricos, nomes, documentos, CNPJ ou dados de cliente.

### Fase B — semântica agregada

Só será escrita depois de analisar a saída da Fase A.

Para cada candidato real, a Fase B deve provar com **contagens agregadas**:

1. identidade/grão;
2. cobertura temporal;
3. se existe valor de posição em uma data;
4. como o sinal se relaciona com débito/crédito;
5. se a diferença entre posições consecutivas reconcilia com os movimentos;
6. efeito de estabelecimento;
7. relação com abertura/encerramento;
8. se o acesso permanece read-only.

Nenhum valor monetário individual precisa sair da máquina.

## Como executar

1. Use a mesma instalação Firebird/Questor já homologada.
2. Use apenas a credencial read-only.
3. Abra uma sessão `isql` contra a base correta.
4. Execute o arquivo inteiro.
5. Salve a saída localmente.
6. Antes de compartilhar, confirme que a saída contém apenas metadados técnicos.
7. Traga a saída para análise da #533.

O arquivo abre transação `READ ONLY ... SNAPSHOT` e termina com `ROLLBACK`.

## Como interpretar

- **Candidato com empresa + conta + data + coluna explícita de saldo/posição:** vai para Fase B.
- **Tabela com apenas débito/crédito do período:** não é saldo; não entra como âncora.
- **View/procedure candidata:** não executar automaticamente. Primeiro analisar contrato/parâmetros e definir uma consulta segura.
- **Somente configuração de zeramento:** pode ajudar a identificar encerramento, mas não prova saldo.
- **Nenhum candidato:** registrar o fato. Não derivar saldo assumindo início zero.

## Gate para implementação

Nenhum Flyway, entidade, endpoint ou tela de Balancete deve ser implementado até a Fase B confirmar uma semântica de saldo confiável.

Quando confirmada, o novo dataset canônico deve receber nome de **posição/saldo** apenas se realmente representar posição em um instante. O nome final será decidido a partir da semântica observada, não do nome da tabela de origem.
