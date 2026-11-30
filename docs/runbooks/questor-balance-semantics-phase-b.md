# Questor — saldo e encerramento, Fase B (#533)

## Objetivo

A Fase A localizou candidatos. A Fase B existe para **provar semântica**, não para implementar saldo ainda.

## FATO CONFIRMADO pela Fase A

### `IMPLSALDOCTB`

É o candidato principal de âncora de saldo porque possui empresa, estabelecimento, moeda, tipo de lançamento, conta, `DATASALDO`, `NATUREZASALDO`, `VALORSALDO`, origem e data-hora de implantação. O estabelecimento permanece dimensão do dado; a Fase B não limita a leitura ao estabelecimento usado na prova de identidade do Connector.

Sua PK é `(CODIGOEMPRESA, CODIGOESTAB, CODIGOMOEDA, TIPOLANCAMENTO, CONTACTB)`; `DATASALDO` não faz parte da identidade.

Isso é compatível com **uma posição implantada por conta/contexto**, mas a interpretação como saldo inicial ainda precisa de prova com dados agregados.

### `PLANOESPECPLANOANTERIOR`

Possui conta atual, sequência, conta/classificação anterior, `DATASALDO`, `NATURSALDO` e `VALORSALDO`.

É candidato de saldo ligado à migração/troca de plano, não saldo corrente por definição.

### `SALDOCTB`

Continua tendo apenas `VALORDEB` e `VALORCRED` por empresa/estabelecimento/conta/data/tipo de lançamento.

A Fase B repete a reconciliação com `LCTOCTB` para garantir que essa estrutura continua sendo tratada como **totais D/C**, não posição acumulada.

### Encerramento

A origem possui estruturas explícitas: `CFGZERAMENTOCTB`, `ZERAMENTOCTBMOEDA`, `ZERAMENTOGER`, `STATUSEXERCSOCIALCTB` e `CFGEMPRESACTB.CONTROLAFECHAM`.

Existem também procedures `TOTALIZARSALDO*` e `SUBTRAIRSALDO*` com parâmetros de entrada. Elas **não serão executadas** na descoberta.

## DECISÃO

Nenhuma tabela entra no contrato canônico só pelo nome.

O reader atual de movimentos filtra por empresa + período e preserva `CODIGOESTAB` no payload; por isso a descoberta de saldo também cobre todos os estabelecimentos da empresa e trata estabelecimento como parte do grão quando a origem o exige.

Para aceitar `IMPLSALDOCTB` como âncora, queremos observar:

1. cobertura útil de contas;
2. data coerente com o início do histórico;
3. natureza coerente com `PLANOESPEC.NATURSALDO`;
4. ausência de ambiguidade de moeda/tipo de lançamento;
5. relação compreensível com saldo de plano anterior;
6. manutenção de `SALDOCTB` reconciliada aos movimentos;
7. encerramentos explicitamente identificáveis.

## Como executar

O arquivo `questor-balance-semantics-phase-b.sql` possui três marcadores:

- `CAST(-1 AS INTEGER) AS EMP`;
- `DATE '1900-01-01' AS INI`;
- `DATE '1900-01-31' AS FIM`.

Substitua localmente:

- `EMP` pelo mesmo código interno usado na descoberta C1/C1b;
- `INI/FIM` por uma janela de 12 meses que inclua um dezembro e, quando possível, o período de controle já homologado.

Não versionar o arquivo local preenchido.

Execute com a mesma conexão/credencial read-only já homologada. É preferível reutilizar o destino e os secrets selados do runtime em vez de digitar credenciais.

## Gate de permissão Firebird

A Fase B depende de `SELECT` em cinco superfícies adicionais que não fazem parte do reader v2 atual:

- `IMPLSALDOCTB`;
- `PLANOESPECPLANOANTERIOR`;
- `ZERAMENTOCTBMOEDA`;
- `STATUSEXERCSOCIALCTB`;
- `CFGEMPRESACTB`.

Se o usuário read-only homologado receber SQLSTATE `28000` nessas tabelas, **não** trocar o Connector para `SYSDBA` e **não** conceder escrita.

Um administrador Firebird pode executar, em uma sessão separada e temporária:

```sql
GRANT SELECT ON IMPLSALDOCTB TO <READ_ONLY_USER>;
GRANT SELECT ON PLANOESPECPLANOANTERIOR TO <READ_ONLY_USER>;
GRANT SELECT ON ZERAMENTOCTBMOEDA TO <READ_ONLY_USER>;
GRANT SELECT ON STATUSEXERCSOCIALCTB TO <READ_ONLY_USER>;
GRANT SELECT ON CFGEMPRESACTB TO <READ_ONLY_USER>;
COMMIT;
```

O nome real do usuário deve ser obtido localmente do runtime/credencial instalada e não deve ser registrado em Issue, PR, log compartilhado ou chat.

Depois do grant:

1. encerrar a sessão administrativa;
2. remover senha administrativa de variáveis de ambiente da sessão;
3. repetir a Fase B usando **o mesmo usuário read-only do Connector**;
4. confirmar que o runtime continua sem permissões de `INSERT`, `UPDATE`, `DELETE`, DDL ou execução administrativa.

O grant é infraestrutura de leitura do Questor. Ele não muda o contrato canônico, não autoriza escrita em dados contábeis e não deve ser embutido no Connector.

## Saída permitida

A saída contém nomes técnicos de dependências/triggers, códigos técnicos, datas mínimas/máximas, contagens e classificações `BATE/DIFERENTE`. Igualdade de valores aparece apenas como contagem.

Não contém descrição de conta, histórico/complemento, participante, CNPJ, documento, valor monetário individual, senha, token ou JDBC.

## Interpretação

### Possível aprovação da âncora

`IMPLSALDOCTB` fica forte para o contrato canônico se a cobertura for suficiente, a data da âncora for coerente com o início da escrituração, a natureza casar com o plano e os totais D/C posteriores continuarem reconciliados aos movimentos.

### Encerramento

`ZERAMENTOCTBMOEDA` fica forte como marcador de encerramento se seus registros tiverem correspondência exata com `LCTOCTB` e a distribuição temporal/códigos técnicos forem coerentes com os períodos encerrados.

`STATUSEXERCSOCIALCTB` e `CFGEMPRESACTB` podem complementar a regra, mas seus códigos precisam ser interpretados antes de virar enum/regra FINEMP.

## Gate de implementação

Depois da saída da Fase B, registrar na #533:

- **FATO CONFIRMADO:** semântica observada;
- **DECISÃO:** dataset canônico ou bloqueio;
- **PONTO ABERTO:** qualquer código/natureza ainda sem interpretação.

Só então abrir branch de implementação com TDD para isolamento Company/AccountingSource, identidade/grão, idempotência, precisão decimal, cobertura, publicação atômica, encerramento e regra de que desconhecido é diferente de zero.
