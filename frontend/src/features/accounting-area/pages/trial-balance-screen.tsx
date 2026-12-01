import { useState, type ReactNode } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Pager } from "../../../components/finemp/pager"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import { useAccountingContext } from "../accounting-context"
import { getTrialBalance, getTrialBalancePeriods } from "../api/accounting-data-api"
import { requestSourceSync } from "../api/accounting-area-api"
import { MovementDrilldownModal, type MovementDrilldownAccount } from "../components/movement-drilldown-modal"
import { SourcePicker } from "../components/source-picker"
import { useCompanySyncStatus, useSessionUserId } from "../hooks/use-accounting-area-queries"
import { effectiveSource, useAccountingSources } from "../hooks/use-accounting-sources"
import type { AccountingScreen } from "../lib/accounting-screens"
import { lastDayOf, monthLabel } from "../lib/accounting-period"
import { accountingV2Access, formatDay } from "../lib/accounting-v2"
import { formatExactDecimal, isNegativeDecimal } from "../lib/exact-decimal"
import { accountingQueryKey } from "../lib/query-keys"
import { pickTrialBalancePeriod, trialBalancePeriodKey, trialBalancePeriodLabel } from "../lib/trial-balance-periods"
import { isRunActive } from "../lib/sync-labels"
import { ScreenHeader } from "./accounting-screen-page"

const PAGE_SIZE = 100

function Money({ value }: { value: string }) {
    return <td className={isNegativeDecimal(value) ? "n neg" : "n"}>{formatExactDecimal(value)}</td>
}

interface TrialBalanceScreenProps {
    screen: AccountingScreen
    competence: string
    baseText: string
    onCompetenceChange: (competence: string) => void
}

/**
 * Balancete operacional (#552/#554): snapshot exato calculado pela consulta
 * oficial da origem. O frontend não deriva saldo, movimento nem sinal.
 * #557: cada snapshot tem o período exato da sincronização; a tela escolhe entre
 * os períodos publicados e nunca soma, recorta ou deriva outro período.
 */
export function TrialBalanceScreen(props: TrialBalanceScreenProps) {
    const { company, companyGrant } = useAccountingContext()
    const userId = useSessionUserId()
    const queryClient = useQueryClient()
    const companyId = company?.companyId ?? null
    const permissions = companyGrant?.permissions ?? []
    const access = accountingV2Access(permissions)
    const sources = useAccountingSources(companyId, permissions)
    const [chosenSource, setChosenSource] = useState<string | null>(null)
    const sourceId = effectiveSource(sources.options, chosenSource)
    const selectedSource = sources.items.find((source) => source.id === sourceId) ?? null
    const canSync = permissions.includes("QUESTOR_SYNC")
    const targetStartDate = `${props.competence}-01`
    const targetEndDate = lastDayOf(props.competence)
    const targetSelectionKey = `${companyId ?? ""}|${sourceId ?? ""}|${targetStartDate}|${targetEndDate}`
    const [syncFeedback, setSyncFeedback] = useState<{ selectionKey: string; text: string } | null>(null)
    const [page, setPage] = useState(0)
    const [chosenPeriod, setChosenPeriod] = useState<string | null>(null)
    const [drilldown, setDrilldown] = useState<MovementDrilldownAccount | null>(null)

    const periods = useQuery({
        queryKey: accountingQueryKey(userId, "trial-balance-periods", companyId, sourceId),
        queryFn: () => getTrialBalancePeriods(companyId as string, sourceId as string),
        enabled: companyId !== null && sourceId !== null && access.ledger,
        retry: false,
    })
    const published = periods.data?.items ?? []
    const targetPeriod = pickTrialBalancePeriod(published, props.competence, null)
    const period = pickTrialBalancePeriod(published, props.competence, chosenPeriod)
    const syncStatus = useCompanySyncStatus(canSync ? companyId : null)
    const selectedSyncSource = syncStatus.data?.items.find((item) => item.accountingSourceId === sourceId)
    const syncActive = isRunActive(selectedSyncSource?.latestRun ?? null)

    const trialBalance = useQuery({
        queryKey: accountingQueryKey(
            userId,
            "trial-balance",
            companyId,
            sourceId,
            period?.startDate ?? null,
            period?.endDate ?? null,
            page,
        ),
        queryFn: () =>
            getTrialBalance(companyId as string, {
                accountingSourceId: sourceId as string,
                startDate: period?.startDate as string,
                endDate: period?.endDate as string,
                page,
                size: PAGE_SIZE,
            }),
        enabled: companyId !== null && sourceId !== null && access.ledger && period !== null,
        retry: false,
    })

    const requestSync = useMutation({
        mutationFn: (submitted: {
            sourceId: string
            startDate: string
            endDate: string
            selectionKey: string
        }) =>
            requestSourceSync(
                submitted.sourceId,
                submitted.startDate,
                submitted.endDate,
                crypto.randomUUID(),
            ),
        onSuccess: async (_response, submitted) => {
            setSyncFeedback({
                selectionKey: submitted.selectionKey,
                text: "Sincronização solicitada. O Connector poderá assumir a competência no próximo ciclo.",
            })
            await queryClient.invalidateQueries({
                queryKey: accountingQueryKey(userId, "sync-status", companyId),
            })
        },
        onError: (error, submitted) => {
            const status = apiErrorStatus(error)
            setSyncFeedback({
                selectionKey: submitted.selectionKey,
                text:
                    status === 409
                        ? "Já existe uma sincronização ativa para esta fonte."
                        : status === 403
                          ? "Seu acesso não permite solicitar a sincronização desta fonte."
                          : "Não foi possível solicitar a sincronização.",
            })
        },
    })

    const syncable =
        canSync &&
        selectedSource?.active === true &&
        selectedSource.type === "QUESTOR" &&
        selectedSource.connectionMode === "CONNECTOR"

    const currentRequestPending =
        requestSync.isPending && requestSync.variables?.selectionKey === targetSelectionKey
    const syncMessage =
        syncFeedback?.selectionKey === targetSelectionKey ? syncFeedback.text : null
    const targetMissing =
        periods.data !== undefined &&
        targetPeriod === null &&
        selectedSource?.type === "QUESTOR"

    const targetSyncPanel = targetMissing ? (
        <div className="warnbar" role="status">
            <div>
                A competência <b>{formatDay(targetEndDate)}</b> ainda não possui Balancete oficial publicado.
                {period ? " O período exibido abaixo é outro snapshot já publicado." : ""}
            </div>
            {syncable ? (
                <div className="actions" style={{ marginTop: 8, gap: 8 }}>
                    <button
                        type="button"
                        className="btn primary"
                        disabled={currentRequestPending || syncActive}
                        onClick={() => {
                            setSyncFeedback(null)
                            requestSync.mutate({
                                sourceId: sourceId as string,
                                startDate: targetStartDate,
                                endDate: targetEndDate,
                                selectionKey: targetSelectionKey,
                            })
                        }}
                    >
                        {currentRequestPending ? "Solicitando…" : syncActive ? "Sincronização em andamento" : "Sincronizar competência"}
                    </button>
                    <button
                        type="button"
                        className="btn sec"
                        disabled={periods.isFetching}
                        onClick={() => void periods.refetch()}
                    >
                        Atualizar períodos
                    </button>
                </div>
            ) : (
                <p className="muted">Solicite a sincronização dessa competência pela fonte contábil.</p>
            )}
            {syncMessage && <p className="muted">{syncMessage}</p>}
        </div>
    ) : null

    let body: ReactNode

    if (!company) {
        body = <div className="empty">Escolha uma empresa no filtro do cabeçalho.</div>
    } else if (!access.ledger) {
        body = (
            <div className="empty">
                Sem acesso ao Balancete desta empresa. Escolher a empresa não libera os dados dela.
            </div>
        )
    } else if (sources.loading) {
        body = <div className="empty">Carregando…</div>
    } else if (sourceId === null) {
        body = (
            <div className="empty">
                Nenhuma fonte contábil desta empresa está visível para o seu acesso.
            </div>
        )
    } else if (periods.isLoading) {
        body = <div className="empty">Carregando…</div>
    } else if (periods.isError) {
        body = (
            <div className="empty">
                {apiErrorStatus(periods.error) === 403
                    ? "Sem acesso ao Balancete desta empresa."
                    : "Não foi possível carregar os períodos publicados do Balancete."}{" "}
                <button type="button" className="lnk" onClick={() => void periods.refetch()}>
                    Tentar de novo
                </button>
            </div>
        )
    } else if (period === null) {
        body =
            published.length === 0 ? (
                <div className="empty">
                    Nenhum Balancete publicado por esta fonte. O Balancete é publicado pela sincronização
                    Questor iniciada no dia 1º e cobre exatamente o período sincronizado; a fonte por arquivo
                    não publica Balancete. Nenhum saldo é estimado pelo FINEMP.
                </div>
            ) : (
                <div className="empty">
                    Nenhum Balancete publicado termina em {monthLabel(props.competence)}. Escolha um dos
                    períodos publicados ou sincronize essa competência a partir do dia 1º.
                </div>
            )
    } else if (trialBalance.isLoading) {
        body = <div className="empty">Carregando…</div>
    } else if (trialBalance.isError) {
        body = (
            <div className="empty">
                {apiErrorStatus(trialBalance.error) === 403
                    ? "Sem acesso ao Balancete desta empresa."
                    : "Não foi possível carregar o Balancete."}{" "}
                <button type="button" className="lnk" onClick={() => void trialBalance.refetch()}>
                    Tentar de novo
                </button>
            </div>
        )
    } else if (trialBalance.data?.availability === "NOT_PUBLISHED") {
        body = (
            <div className="empty">
                O Balancete deste período não está mais publicado. Atualize a lista de períodos; nenhum
                saldo é estimado pelo FINEMP.
            </div>
        )
    } else if (trialBalance.data) {
        const data = trialBalance.data

        body = (
            <>
                <div className="tbl-wrap">
                    <table>
                        <thead>
                            <tr>
                                <th>Classificação</th>
                                <th>Conta</th>
                                <th>Descrição</th>
                                <th className="r">Saldo anterior</th>
                                <th className="r">Débito</th>
                                <th className="r">Crédito</th>
                                <th className="r">Movimento</th>
                                <th className="r">Saldo atual</th>
                                <th>Ações</th>
                            </tr>
                        </thead>
                        <tbody>
                            {data.items.map((row) => (
                                <tr key={row.sourceAccountId}>
                                    <td className="mono">{row.classificationCode}</td>
                                    <td className="mono">{row.sourceAccountId}</td>
                                    <td>{row.description}</td>
                                    <Money value={row.openingBalance} />
                                    <Money value={row.debitTotal} />
                                    <Money value={row.creditTotal} />
                                    <Money value={row.movement} />
                                    <Money value={row.closingBalance} />
                                    <td>
                                        <button
                                            type="button"
                                            className="lnk"
                                            onClick={() =>
                                                setDrilldown({
                                                    accountId: row.accountId,
                                                    accountingSourceId: sourceId as string,
                                                    accountKey: row.classificationCode,
                                                    description: row.description,
                                                    classificationPrefix:
                                                        row.accountType === "S" || row.accountType === "1"
                                                            ? row.classificationCode
                                                            : undefined,
                                                })
                                            }
                                        >
                                            Movimentos
                                        </button>
                                    </td>
                                </tr>
                            ))}
                            {data.items.length === 0 && (
                                <tr>
                                    <td colSpan={9} className="empty">
                                        Balancete publicado sem contas para esta competência.
                                    </td>
                                </tr>
                            )}
                        </tbody>
                    </table>
                </div>
                <Pager
                    page={data.page}
                    totalPages={data.totalPages}
                    disabled={trialBalance.isFetching}
                    onChange={setPage}
                />
            </>
        )
    }

    return (
        <section id="p-ctbbal" className="grid" style={{ gap: 18 }} data-handoff="C2.9">
            <ScreenHeader {...props} />

            <div className="panel">
                <div className="toolbar">
                    <div className="l">
                        <h3 style={{ margin: 0 }}>Balancete da base contábil</h3>
                    </div>
                    <div className="rr">
                        <SourcePicker
                            options={sources.options}
                            value={sourceId}
                            onChange={(value) => {
                                setChosenSource(value)
                                setChosenPeriod(null)
                                setDrilldown(null)
                                setPage(0)
                            }}
                        />
                        <label>
                            Competência{" "}
                            <input
                                type="month"
                                className="search"
                                value={props.competence}
                                onChange={(event) => {
                                    if (event.target.value) {
                                        props.onCompetenceChange(event.target.value)
                                        setChosenPeriod(null)
                                        setDrilldown(null)
                                        setPage(0)
                                    }
                                }}
                            />
                        </label>
                        <label>
                            Período publicado{" "}
                            <select
                                className="search"
                                value={period ? trialBalancePeriodKey(period) : ""}
                                disabled={published.length === 0}
                                onChange={(event) => {
                                    setChosenPeriod(event.target.value || null)
                                    setDrilldown(null)
                                    setPage(0)
                                }}
                            >
                                {period === null && <option value="">—</option>}
                                {published.map((item) => (
                                    <option key={trialBalancePeriodKey(item)} value={trialBalancePeriodKey(item)}>
                                        {trialBalancePeriodLabel(item)}
                                    </option>
                                ))}
                            </select>
                        </label>
                    </div>
                </div>

                <p className="sub">
                    Saldo anterior, débitos, créditos, movimento e saldo atual como calculados pela consulta
                    operacional oficial da origem contábil. O FINEMP apenas apresenta o snapshot publicado,
                    com o período exato da sincronização
                    {period ? (
                        <>
                            : <b>{trialBalancePeriodLabel(period)}</b>
                        </>
                    ) : null}
                    .
                </p>

                {targetSyncPanel}
                {body}
            </div>

            {drilldown && companyId && period && (
                <MovementDrilldownModal
                    companyId={companyId}
                    account={drilldown}
                    initialPeriod={{ startDate: period.startDate, endDate: period.endDate }}
                    onClose={() => setDrilldown(null)}
                />
            )}
        </section>
    )
}
