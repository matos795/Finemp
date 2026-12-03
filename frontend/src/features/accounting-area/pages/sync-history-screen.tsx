import { useState, type ReactNode } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Pager } from "../../../components/finemp/pager"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import { useAccountingContext } from "../accounting-context"
import { cancelSyncRun, listSourceSyncRuns } from "../api/accounting-area-api"
import { SourcePicker } from "../components/source-picker"
import { SyncRunDetailModal } from "../components/sync-run-detail-modal"
import { SyncSchedulePanel } from "../components/sync-schedule-panel"
import { useCompanySyncStatus, useSessionUserId } from "../hooks/use-accounting-area-queries"
import type { AccountingScreen } from "../lib/accounting-screens"
import { formatDay, formatInstant } from "../lib/accounting-v2"
import { accountingQueryKey } from "../lib/query-keys"
import { isRunActive, runChip } from "../lib/sync-labels"
import {
    SYNC_STATUS_FILTERS,
    canCancelRun,
    cancelRunError,
    syncFailureLabel,
    syncSourceOptions,
    type SyncRunItem,
    type SyncRunStatus,
} from "../lib/sync-history"
import { ScreenHeader } from "./accounting-screen-page"

const PAGE_SIZE = 20

interface SyncHistoryScreenProps {
    screen: AccountingScreen
    competence: string
    baseText: string
    onCompetenceChange: (competence: string) => void
}

function count(value: number | null) {
    return value === null ? "—" : value.toLocaleString("pt-BR")
}

/**
 * Sincronizações (#581): histórico de SyncRun por fonte, com transições,
 * tentativas e cancelamento da execução que ainda aguarda o Connector. Mostra
 * o período solicitado e as contagens da execução, sem alegar cobertura.
 */
export function SyncHistoryScreen(props: SyncHistoryScreenProps) {
    const { company, companyGrant } = useAccountingContext()
    const userId = useSessionUserId()
    const queryClient = useQueryClient()
    const companyId = company?.companyId ?? null
    const canSync = companyGrant?.permissions.includes("QUESTOR_SYNC") ?? false
    const status = useCompanySyncStatus(canSync ? companyId : null)
    const options = syncSourceOptions(status.data?.items ?? [])
    const [chosenSource, setChosenSource] = useState<string | null>(null)
    const sourceId = options.find((option) => option.id === chosenSource)?.id ?? options[0]?.id ?? null
    const selectedSource = status.data?.items.find((source) => source.accountingSourceId === sourceId) ?? null
    const [statusFilter, setStatusFilter] = useState<SyncRunStatus | null>(null)
    const [page, setPage] = useState(0)
    const [detail, setDetail] = useState<SyncRunItem | null>(null)
    const [message, setMessage] = useState<{ text: string; error: boolean } | null>(null)

    // Novo pedido (modal de contexto, Balancete) muda a última execução da fonte: o histórico acompanha.
    const latestRun = status.data?.items.find((source) => source.accountingSourceId === sourceId)?.latestRun ?? null
    const latestRunSignature = latestRun ? `${latestRun.id}:${latestRun.status}` : "-"

    const runs = useQuery({
        queryKey: accountingQueryKey(userId, "sync-runs", companyId, sourceId, latestRunSignature, statusFilter, page),
        queryFn: () => listSourceSyncRuns(sourceId as string, { status: statusFilter, page, size: PAGE_SIZE }),
        enabled: companyId !== null && sourceId !== null && canSync,
        retry: false,
        // Mantém a lista na atualização, mas nunca mostra linhas de outra fonte.
        placeholderData: (previous, previousQuery) => (previousQuery?.queryKey[4] === sourceId ? previous : undefined),
        // Enquanto houver execução solicitada ou em andamento na página, acompanha o estado.
        refetchInterval: (current) => (current.state.data?.items.some((run) => isRunActive(run)) ? 5_000 : false),
    })

    const cancel = useMutation({
        mutationFn: (run: SyncRunItem) => cancelSyncRun(run.accountingSourceId, run.id),
        onSuccess: async () => {
            setMessage({ text: "Execução cancelada. Uma nova sincronização já pode ser solicitada.", error: false })
            await Promise.all([
                queryClient.invalidateQueries({ queryKey: accountingQueryKey(userId, "sync-runs", companyId) }),
                queryClient.invalidateQueries({ queryKey: accountingQueryKey(userId, "sync-status", companyId) }),
            ])
        },
        onError: (error) => setMessage({ text: cancelRunError(apiErrorStatus(error)), error: true }),
    })

    let body: ReactNode

    if (!company) {
        body = <div className="empty">Escolha uma empresa no filtro do cabeçalho.</div>
    } else if (!canSync) {
        body = (
            <div className="empty">
                Sem acesso à sincronização desta empresa (QUESTOR_SYNC). Escolher a empresa não libera os dados dela.
            </div>
        )
    } else if (status.isLoading) {
        body = <div className="empty">Carregando…</div>
    } else if (status.isError) {
        body = (
            <div className="empty">
                {apiErrorStatus(status.error) === 403
                    ? "Sem acesso à sincronização desta empresa (QUESTOR_SYNC)."
                    : "Não foi possível consultar as fontes desta empresa."}{" "}
                <button type="button" className="lnk" onClick={() => void status.refetch()}>
                    Tentar de novo
                </button>
            </div>
        )
    } else if (sourceId === null) {
        body = (
            <div className="empty">
                Nenhuma fonte sincronizada pelo Questor nesta empresa. Importações por arquivo têm o próprio histórico
                em Importar Razão.
            </div>
        )
    } else if (runs.isLoading) {
        body = <div className="empty">Carregando…</div>
    } else if (runs.isError) {
        body = (
            <div className="empty">
                {apiErrorStatus(runs.error) === 403
                    ? "Sem acesso à sincronização desta empresa (QUESTOR_SYNC)."
                    : "Não foi possível carregar o histórico de sincronizações."}{" "}
                <button type="button" className="lnk" onClick={() => void runs.refetch()}>
                    Tentar de novo
                </button>
            </div>
        )
    } else if (runs.data) {
        const data = runs.data

        body = (
            <>
                <div className="tbl-wrap">
                    <table>
                        <thead>
                            <tr>
                                <th>Solicitada em</th>
                                <th>Período solicitado</th>
                                <th>Situação</th>
                                <th className="r">Lidos</th>
                                <th className="r">Importados</th>
                                <th className="r">Ignorados</th>
                                <th>Concluída em</th>
                                <th>Falha</th>
                                <th />
                            </tr>
                        </thead>
                        <tbody>
                            {data.items.map((run) => {
                                const chip = runChip(run)

                                return (
                                    <tr key={run.id}>
                                        <td className="mono">{formatInstant(run.requestedAt)}</td>
                                        <td className="mono">
                                            {formatDay(run.startDate)} a {formatDay(run.endDate)}
                                        </td>
                                        <td>
                                            <span className={`stc ${chip.tone}`}>{chip.label}</span>
                                        </td>
                                        <td className="n">{count(run.readCount)}</td>
                                        <td className="n">{count(run.importedCount)}</td>
                                        <td className="n">{count(run.skippedCount)}</td>
                                        <td className="mono">{run.finishedAt ? formatInstant(run.finishedAt) : "—"}</td>
                                        <td className="wrapcell">{syncFailureLabel(run.failureCode) || "—"}</td>
                                        <td className="ctb-acts">
                                            <button type="button" className="btn sq" onClick={() => setDetail(run)}>
                                                Detalhes
                                            </button>
                                            {canCancelRun(run) && (
                                                <button
                                                    type="button"
                                                    className="btn sq"
                                                    disabled={cancel.isPending}
                                                    onClick={() => {
                                                        if (
                                                            window.confirm(
                                                                `Cancelar a sincronização de ${formatDay(run.startDate)} a ${formatDay(run.endDate)}? Ela ainda não foi iniciada pelo Connector.`,
                                                            )
                                                        ) {
                                                            setMessage(null)
                                                            cancel.mutate(run)
                                                        }
                                                    }}
                                                >
                                                    Cancelar
                                                </button>
                                            )}
                                        </td>
                                    </tr>
                                )
                            })}
                            {data.items.length === 0 && (
                                <tr>
                                    <td colSpan={9} className="empty">
                                        {statusFilter === null
                                            ? "Nenhuma sincronização solicitada para esta fonte."
                                            : "Nenhuma sincronização com esta situação."}
                                    </td>
                                </tr>
                            )}
                        </tbody>
                    </table>
                </div>
                <Pager page={data.page} totalPages={data.totalPages} disabled={runs.isFetching} onChange={setPage} />
            </>
        )
    }

    return (
        <section id="p-ctbsync" className="grid" style={{ gap: 18 }} data-handoff="C2.9">
            <ScreenHeader {...props} />

            {sourceId && selectedSource && canSync && (
                <SyncSchedulePanel key={sourceId} sourceId={sourceId} sourceActive={selectedSource.active} />
            )}

            <div className="panel">
                <div className="toolbar">
                    <div className="l">
                        <h3 style={{ margin: 0 }}>Histórico de sincronizações</h3>
                    </div>
                    <div className="rr">
                        <SourcePicker
                            options={options}
                            value={sourceId}
                            onChange={(value) => {
                                setChosenSource(value)
                                setPage(0)
                                setMessage(null)
                            }}
                        />
                        <label>
                            Situação{" "}
                            <select
                                className="search"
                                value={statusFilter ?? ""}
                                onChange={(event) => {
                                    setStatusFilter((event.target.value || null) as SyncRunStatus | null)
                                    setPage(0)
                                }}
                            >
                                {SYNC_STATUS_FILTERS.map((filter) => (
                                    <option key={filter.label} value={filter.value ?? ""}>
                                        {filter.label}
                                    </option>
                                ))}
                            </select>
                        </label>
                    </div>
                </div>

                <p className="sub">
                    Cada linha é um pedido de sincronização ao Questor: o período solicitado, a situação e as contagens
                    registradas pela própria execução. Uma execução ainda aguardando o Connector pode ser cancelada para
                    liberar um novo pedido. Novos pedidos são feitos no seletor de empresa ou na tela Balancete.
                </p>

                {message && (
                    <div className={message.error ? "warnbar" : "sub"} role="status">
                        {message.text}
                    </div>
                )}

                {body}
            </div>

            {detail && companyId && (
                <SyncRunDetailModal
                    companyId={companyId}
                    run={runs.data?.items.find((run) => run.id === detail.id) ?? detail}
                    onClose={() => setDetail(null)}
                />
            )}
        </section>
    )
}
