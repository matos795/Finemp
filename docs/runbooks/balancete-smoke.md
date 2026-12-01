# Balancete — smoke ponta a ponta no Connector instalado (#533)

Objetivo: provar `TRIAL_BALANCE` real em toda a cadeia (Questor → Connector → FINEMP → PostgreSQL → API → tela), comparando os valores com a consulta operacional que o escritório já usa.

Não registrar em Issue, chat ou log: CNPJ, nomes de contas reais, valores reais, caminhos internos, usuários ou segredos. Na #533, registrar só os resultados (OK/divergente, quantidade de contas conferidas, status da SyncRun).

## FATO CONFIRMADO (código)
- O Connector publica `TRIAL_BALANCE` somente quando a SyncRun **começa no dia 1º** de um mês.
- O snapshot tem **o período exato da SyncRun**:
  - `01/11–30/11` → Balancete de novembro;
  - `01/01–30/11` → um único Balancete acumulado de janeiro a novembro;
  - `01/11–26/11` → Balancete parcial até 26/11.
- A tela lista os períodos publicados (#557) e não soma nem recorta snapshots.
- Repetir **o mesmo período sem mudança** é idempotente.
- Após #561/V62, uma mudança legítima nos agregados da origem cria uma nova revisão vigente de `TRIAL_BALANCE`/totais, preservando a revisão anterior. Conflito financeiro de um movimento já existente continua fail-closed.

## Pré-requisitos
- Deploy da `main` com #553, #556 e #559 em produção (Railway com status SUCCESS).
- Connector instalado conforme `docs/operations/connector-production-rollout.md`.
- Usuário com `QUESTOR_SYNC` (pedir sincronização) e `ACCOUNTING_MOVEMENT_VIEW` (ver o Balancete) na Company.

## 1. Atualizar o Connector
1. Baixar o artifact `finemp-connector-<commit>` da execução **Backend CI** de um commit da `main` igual ou posterior a `de1e6756` (#553).
2. Verificar o SHA-256 (seção 3 do rollout).
3. Atualizar pelo instalador (seção 9, "Rotação de credencial ou atualização do JAR/configuração"):
   - reexecutar `connector-windows-install.ps1` com o novo JAR;
   - não editar arquivos protegidos à mão.
4. Confirmar que o runtime voltou a rodar (`connector-windows-control.ps1`).

## 2. Sincronizar um mês fechado
1. FINEMP → Contabilidade → seletor de empresa → **Sincronizar período**.
2. De `01/MM/AAAA` até o último dia do mesmo mês. Escolher um mês já encerrado no Questor.
3. Aguardar o status **concluída**. Se falhar, anotar só o código (`failureCode`) e seguir para "Falhas".

## 3. Conferir na tela
1. Abrir `/contabilidade/central-de-fechamento/base-contabil/balancete`.
2. Competência = o mês sincronizado. Em **Período publicado**, conferir `01/MM/AAAA a último dia`.
3. Rodar no Questor a consulta operacional oficial do Balancete para a mesma empresa e o mesmo período.
4. Comparar ao menos 5 contas: 2 sintéticas, 3 analíticas, e pelo menos uma de saldo credor. Conferir em cada uma:
   - saldo anterior;
   - débito;
   - crédito;
   - movimento;
   - saldo atual.
5. Os valores devem bater **centavo a centavo**. Qualquer diferença é divergente: não arredondar.

## 4. Idempotência
1. Sincronizar de novo o mesmo período **sem mudanças no Questor**.
2. Esperado: SyncRun concluída e Balancete idêntico.

## 5. (Opcional) Homologar a revisão de agregados (#561)
Só em empresa e período de teste combinados com o escritório, e somente depois de V62 estar em produção:
1. Incluir um **novo** lançamento de teste no Questor dentro do mês já sincronizado.
2. Sincronizar novamente o mesmo período.
3. Esperado: SyncRun **concluída**; o novo movimento é importado; Balancete e totais passam a mostrar a revisão mais recente.
4. Conferir novamente as contas afetadas contra a consulta oficial.
5. Repetir a SyncRun sem nova mudança: deve ser idempotente e não criar outra revisão financeira.
6. Estornar o lançamento de teste no Questor conforme a rotina do escritório e, se o estorno gerar um novo lançamento, sincronizar novamente.

Não use este teste para editar conta/data/valor de um movimento já publicado. A semântica de edição/exclusão de movimentos individuais continua aberta e conflitos financeiros permanecem fail-closed.

## Falhas
| Código | Leitura |
|---|---|
| `DATA_CONFLICT` | Conflito financeiro em fato de identidade estável (por exemplo, movimento já publicado com conta/data/valor divergente). Mudança legítima apenas nos agregados não deve mais gerar este código após V62. |
| `RESOURCE_LIMIT` | Plano ou Balancete acima do limite de linhas do Connector. |
| `READ_FAILED` | Consulta na origem falhou. Ver permissões read-only (Fase B, `SALDOCTB`/`SALDOCTBMENSAL`). |
| `INVALID_PAYLOAD` | Linha do Balancete com conta fora do plano lido, ou valor inválido. |

## Registro na #533
Registrar somente: data, commit do artifact, período (mês/ano), status da SyncRun, quantidade de contas conferidas, resultado (OK/divergente) e resultado da idempotência.
