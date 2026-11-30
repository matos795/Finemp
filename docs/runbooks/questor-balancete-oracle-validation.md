# Questor — validação de saldo pelo Balancete oficial (#533)

## Objetivo

A descoberta de banco não encontrou uma posição de saldo armazenada e utilizável para a empresa homologada:

- `IMPLSALDOCTB`: sem linhas;
- `PLANOESPECPLANOANTERIOR`: sem linhas;
- `ZERAMENTOCTBMOEDA`: sem linhas;
- `SALDOCTB`: confirmado como débito/crédito diário, não posição acumulada.

Portanto, o próximo gate usa o **Balancete gerado pelo próprio Questor como oráculo funcional** para validar qualquer fórmula de posição antes de criar um dataset canônico no FINEMP.

## FATO CONFIRMADO — documentação Questor

A documentação pública do Questor descreve o Balancete/consulta com:

- Saldo Anterior;
- Débitos;
- Créditos;
- Saldo Atual.

A documentação também registra que a consulta recalcula saldos quando lançamentos são alterados e que o Desktop permite exportar a consulta de Balancete Débito Crédito Movimento em XLS/XLSX.

Referências:

- https://docs.questor.com.br/pt-br/Produtos/Gest%C3%A3oCont%C3%A1bil/Contabilidade/Lan%C3%A7amentosCont%C3%A1beis/Conciliar-Lancamentos-Contabeis
- https://docs.questor.com.br/pt-br/Produtos/Gest%C3%A3oCont%C3%A1bil/Contabilidade/balancete-aneel
- https://central.questor.com.br/?produto=1000&r=planejamento%2Fversao%2Fajuda&versao=26.11.0.0

## DECISÃO

Não assumir `saldo inicial = 0` apenas porque as tabelas de implantação estão vazias.

A primeira implementação de saldo só pode começar se conseguirmos reproduzir a saída oficial do Questor, por conta, a partir de dados read-only do Firebird.

A validação deve permanecer local. Nenhuma planilha de cliente com valores, descrições ou razão social deve ser enviada para Issue, PR ou chat.

## Gate C — exportar um Balancete oficial

Na mesma empresa homologada, abrir a consulta **Balancete Débito Crédito Movimento** no Questor Desktop.

Primeiro recorte de validação:

- período: **01/05/2025 a 31/05/2025**;
- uma única empresa;
- manter o tipo de saldo usado operacionalmente no Balancete padrão da contabilidade;
- não limitar a uma conta específica;
- não selecionar apenas contas sintéticas;
- manter as colunas de Saldo Anterior, Débito, Crédito e Saldo Atual.

Não inferir a equivalência entre o rótulo da UI e `TIPOLANCAMENTO=LN`; essa relação será provada pela comparação.

Exportar pela própria consulta:

1. botão direito;
2. **Exportar**;
3. Excel XLSX;
4. opção **Completo**.

Salvar somente na máquina da contabilidade, por exemplo:

`C:\Finemp\balancete-oraculo-2025-05.xlsx`

O arquivo **não deve ser commitado nem enviado para o chat**.

## Gate D — inspeção sanitizada do XLSX

Antes de comparar valores, rodar uma inspeção local que retorne somente:

- quantidade de abas;
- quantidade aproximada de linhas/colunas;
- posição das colunas reconhecidas como conta, saldo anterior, débito, crédito e saldo atual;
- número da linha de cabeçalho;
- nenhuma razão social;
- nenhuma descrição;
- nenhum código de conta;
- nenhum valor monetário.

Com essa saída, escrever o comparador local específico para o layout real exportado.

## Gate E — comparação local

O comparador deverá cruzar somente contas analíticas identificáveis no XLSX e no `PLANOESPEC`.

Para cada conta, comparar:

1. saldo anterior oficial do Questor;
2. débitos do período;
3. créditos do período;
4. saldo atual oficial do Questor;
5. candidato reconstruído a partir do Firebird.

A saída compartilhável será apenas:

- contas comparáveis;
- `DEBITO_BATE` / `DEBITO_DIFERENTE`;
- `CREDITO_BATE` / `CREDITO_DIFERENTE`;
- `SALDO_ANTERIOR_BATE` / `SALDO_ANTERIOR_DIFERENTE`;
- `SALDO_ATUAL_BATE` / `SALDO_ATUAL_DIFERENTE`;
- contas não comparáveis;
- motivo agregado de não comparação.

Nenhum valor individual sai da máquina.

## Hipóteses a testar — não são regras

### H1 — posição reproduzível pelo histórico

Se, para o recorte oficial, os saldos anterior/atual do Questor forem reproduzidos integralmente pelos movimentos históricos disponíveis no Firebird, podemos investigar qual data/condição constitui a âncora efetiva dessa empresa.

Isso **não** autoriza generalizar `zero` para outras empresas.

### H2 — natureza da conta participa do sinal

A documentação do Questor registra que o saldo anterior do Balancete é tratado conforme a natureza da conta. Portanto, `PLANOESPEC.NATURSALDO` deve ser validado na fórmula antes de virar enum/regra FINEMP.

### H3 — sintéticas são calculadas

Contas sintéticas podem ser totalizadas a partir de analíticas/hierarquia. Para descobrir posição básica, a comparação inicial deve privilegiar contas analíticas; sintéticas entram em uma prova posterior de agregação.

## Critério de decisão

### Aprovar fundação de saldo

Somente se:

- os totais D/C continuarem 100% reconciliados;
- saldo anterior e saldo atual oficiais forem reproduzidos no recorte de controle;
- a semântica de natureza/sinal estiver comprovada;
- o início da série puder ser definido sem transformar ausência de dado em zero;
- estabelecimento e tipo de saldo/posting forem tratados no grão correto.

### Bloquear implementação

Se a posição oficial depender de estado não disponível via origem read-only, configuração não identificada ou cálculo proprietário que não conseguimos reproduzir de forma estável.

Nesse cenário o FINEMP pode continuar exibindo movimentos e totais D/C, mas Balancete permanece indisponível até existir uma fonte autoritativa.

## Segurança

- Questor/Firebird continua read-only para o Connector.
- A planilha exportada é artefato local temporário.
- Não versionar XLS/XLSX.
- Não enviar valores/descrições reais.
- Não usar SYSDBA para leitura do Connector.
- Não executar procedures `TOTALIZAR*`/`SUBTRAIR*` para obter saldo.
