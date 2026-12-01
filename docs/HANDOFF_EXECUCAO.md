# HANDOFF_EXECUCAO — MVP contábil FINEMP

Estado operacional da execução. Curto: o detalhe está nas referências e nas Issues.
Atualizar a cada merge.

Referências (cópias fiéis, não editar o conteúdo):
[HANDOFF_CONTABIL](reference/HANDOFF_CONTABIL.md) (produto/protótipo) ·
[GAP_CONTABIL](reference/GAP_CONTABIL.md) (auditoria da `main` `2c18461`, backlog M1–M7 e C1–C14, pontos O1–O21) ·
[accounting-area-map](reference/accounting-area-map.md) (mapa tela → rota → API do shell contábil) ·
[FRONTEND_CONTABIL_REFERENCE](reference/FRONTEND_CONTABIL_REFERENCE.md) (referência visual oficial do protótipo; o pacote com HTML/JS/capturas contém dados reais e **não** é versionado).

## Arquitetura (fixa)

- Login único. Depois dele: Área da Empresa ou Área da Contabilidade. Sem cadastro duplicado.
- Hierarquia `AccountingFirm → Client → Company → AccountingSource`.
- Administração / Onboarding SaaS é transversal à plataforma; não pertence a nenhuma das áreas.
- Questor/Firebird é **somente leitura**. O FINEMP mantém cópia sincronizada em PostgreSQL (SyncRun + Connector).
- Regras contábeis autoritativas ficam no backend; o React só apresenta.
- Selecionar uma Company na navegação **não** concede acesso aos dados dela: dados seguem `CompanyPermission` (`/api/auth/me`).
- Layout do módulo contábil = referência congelada do frontend João/Claude. Tela sem API oficial fica visível com "Em breve" e sem dado; nada de mock como dado real.

## Decisões aprovadas

- M1 (Issue #435): usuário comum vê só Companies com grant e seus ancestrais; `HIERARCHY_VIEW` lê toda a hierarquia da contabilidade sem mutação; `HIERARCHY_MANAGE` administra e satisfaz leitura; `ACCOUNTING_SOURCE_VIEW` lê fontes; `ACCOUNTING_SOURCE_MANAGE` administra e satisfaz leitura; SYSTEM_ADMIN global sem grant de contabilidade; carteira via `GET /api/auth/accounting-portfolio`, identidade só pela sessão.
- Ordem técnica: M1 → shell/M2 → M3 → M4 → M5 → M6 → M7; depois C1 → C2 → C3 → C4.
- Pontos O1–O21 do GAP continuam **DECISÃO DE PRODUTO NECESSÁRIA**, salvo o recorte de O1 decidido no M1.

## Em andamento

| Item | Issue | Branch | PR | CI |
| --- | --- | --- | --- | --- |
| — | — | — | — | — |

## Concluído (merge com CI verde)

### Até 25/11 — fundação M1–M7 e shell
| Item | Issue | PR | Entrega |
| --- | --- | --- | --- |
| M1 carteira e permissões de leitura | #435 | #438 | `GET /api/auth/accounting-portfolio`; `HIERARCHY_VIEW`, `ACCOUNTING_SOURCE_VIEW` |
| M3–M6 leituras | #440–#446 | #441–#447 | sincronização por fonte, contas importadas, movimentos paginados exatos, DRE agregada |
| M7 aceite vertical (backend) | #448 | #450 | login → carteira → fonte → SyncRun real → contas → movimentos → DRE → logout |
| DRE sem 500 (mitigação de #449) | #449 (aberta) | #451 | período invertido → 400; valor negativo → 422 `DRE_UNSUPPORTED_NEGATIVE_AMOUNT` |
| M2 shell da Área da Contabilidade | #452/#454 | #453/#455 | layout João/Claude, De-Para, Composição, fontes/sincronização, DRE do pré-fechamento |
| C1 descoberta Questor read-only | #457 | #458/#461/#463 | kits de descoberta + contrato canônico v2 (`docs/architecture/canonical-accounting-contract-v2.md`) |

### 25/11–01/12 — contrato canônico v2 ponta a ponta
| Bloco | PRs | Entrega |
| --- | --- | --- |
| C2.0–C2.7 backend/Connector | #476, #478, #495–#508 | fail-closed, núcleo v2, persistência, cobertura por dataset/intervalos, reader v2 (plano completo, totais D/C, catálogo), wire v2 negociado, publicação atômica |
| C2.8 APIs de leitura v2 | #509, #512, #514 | plano completo, metadados, totais D/C, cobertura, catálogo; fontes legíveis; revogação fresh |
| C2.9 telas | #510, #516 | Plano de Contas, Movimentos, Totais D/C, De-Para CHART-aware, Composição, DRE/Pré-fechamento com cobertura |
| FILE_IMPORT (Razão por arquivo) | #477, #484, #488, #517–#523, #531 | arquitetura, preview HTML_XLS, confirmação idempotente, tela Importar Razão em 2 etapas |
| Diagnóstico das Bases (parcial) | #531 | verificações sobre contratos oficiais; balanço/encerramentos Em breve |
| Connector Windows / Manager | #479, #525, #527, #537, #548 | runtime autocontido, ACL protegida, status/start/stop/restart, roteiro de aceite físico |
| Compatibilidade v1→v2 e diagnóstico de conflito | #535, #538, #540, #542, #544, #546 | contas legadas, padding, descrição/histórico autoritativos, `DATA_CONFLICT` diagnosticável sem dado contábil |
| Saldo/Balancete (#533) | #547, #549–#551, #553, #556, #559 | descoberta read-only, `TRIAL_BALANCE` canônico pela consulta oficial do escritório, API exata, tela **Base contábil → Balancete** com períodos publicados |

**FATO CONFIRMADO (30/11):** Questor real → Connector → PostgreSQL → UI funcionou de ponta a ponta para Plano completo, Movimentos, Totais D/C e De-Para; reprocessamento sem duplicação.

## Bloqueios (ação humana ou decisão)

| Bloqueio | Issue | Ação mínima |
| --- | --- | --- |
| Smoke físico do Balancete | #533 | atualizar Connector, sincronizar mês fechado a partir do dia 1º, conferir 5 contas — `docs/runbooks/balancete-smoke.md` |
| Re-sync de período com lançamento novo/retroativo → `DATA_CONFLICT` em Balancete/totais | #561 | **decisão**: versionar agregados da origem (proposta) ou congelar período |
| Aceite físico do runtime Windows (logoff/login, reboot, falha de rede + recuperação) | #310 | executar seção 10 de `docs/operations/connector-production-rollout.md` |
| Provisionar empresa piloto e acesso do escritório | #465 | Onboarding SaaS com dados reais no formulário seguro (checklist na Issue) |
| Amostra sanitizada real de Razão (FILE_IMPORT em produção) | #466 | 1–2 arquivos reais sanitizados |
| Valor negativo na DRE | #449 | **decisão** de semântica |
| Telas C/D/E da auditoria (cfpre média/alertas, De-Para saldo 12m, congelados, pacote, fiscal, folha) | #529 | decisões O1–O21 e respostas de João/Rodrigo |

## Ambiente de sessão (não versionar)

- Iniciar `dockerd` se o daemon não estiver ativo.
- Testcontainers: `~/.testcontainers.properties` com `hub.image.name.prefix=mirror.gcr.io/` (Docker Hub anônimo responde 429).
- `backend/mvnw` está sem bit executável no git: usar `sh ./mvnw` (ou `mvn` do sistema).
- Smoke tests Questor/Firebird real exigem `FINEMP_QUESTOR_SMOKE_TEST=true` e credencial real; pulados no gate local e na CI, não contam como executados.

## Próxima tarefa

1. Fechar #533 com o smoke físico do Balancete (ação humana) e registrar o resultado sanitizado.
2. Decidir #561 antes da operação mensal recorrente; implementar a decisão com TDD (persistência + publicação + leitura).
3. Fechar #310 com evidência física do lifecycle Windows.
4. Com o Balancete validado: reavaliar na #529 Diagnóstico (balanço), Pré-fechamento e De-Para (saldo) — só com regra confirmada.
