import { useEffect, useRef } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import { listSyncRunAttempts, listSyncRunEvents } from "../api/accounting-area-api"
import { useSessionUserId } from "../hooks/use-accounting-area-queries"
import { formatDay, formatInstant } from "../lib/accounting-v2"
import { accountingQueryKey } from "../lib/query-keys"
import { isRunActive, runChip } from "../lib/sync-labels"
import {
    attemptStatusLabel,
    conflictDiagnosticLabel,
    eventActorLabel,
    syncFailureLabel,
    type SyncRunItem,
} from "../lib/sync-history"

interface SyncRunDetailModalProps {
    companyId: string
    run: SyncRunItem
    onClose: () => void
}

function LoadError({ error, what, onRetry }: { error: unknown; what: string; onRetry: () => void }) {
    return (
        <div className="empty">
            {apiErrorStatus(error) === 403
                ? "Sem acesso à sincronização desta empresa (QUESTOR_SYNC)."
                : `Não foi possível carregar ${what}.`}{" "}
            <button type="button" className="lnk" onClick={onRetry}>
                Tentar de novo
            </button>
        </div>
    )
}

/**
 * Detalhe de uma SyncRun (#581): transições de status e tentativas, como o
 * backend as registra. Identificadores de usuário/Connector não são exibidos.
 */
export function SyncRunDetailModal({ companyId, run, onClose }: SyncRunDetailModalProps) {
    const userId = useSessionUserId()
    // Execução ativa: acompanha transições e tentativas enquanto o Connector trabalha.
    const active = isRunActive(run)
    const events = useQuery({
        queryKey: accountingQueryKey(userId, "sync-runs", companyId, run.accountingSourceId, run.id, "events"),
        queryFn: () => listSyncRunEvents(run.accountingSourceId, run.id),
        retry: false,
        refetchInterval: active ? 5_000 : false,
    })
    const attempts = useQuery({
        queryKey: accountingQueryKey(userId, "sync-runs", companyId, run.accountingSourceId, run.id, "attempts"),
        queryFn: () => listSyncRunAttempts(run.accountingSourceId, run.id),
        retry: false,
        refetchInterval: active ? 5_000 : false,
    })
    const { refetch: refetchEvents } = events
    const { refetch: refetchAttempts } = attempts

    // Mudou a situação (ex.: concluiu entre dois ciclos): lê o estado final.
    const shownStatus = useRef(run.status)
    useEffect(() => {
        if (shownStatus.current === run.status) return
        shownStatus.current = run.status
        void refetchEvents()
        void refetchAttempts()
    }, [run.status, refetchEvents, refetchAttempts])
    const chip = runChip(run)

    useEffect(() => {
        const onKey = (event: KeyboardEvent) => {
            if (event.key === "Escape") onClose()
        }

        window.addEventListener("keydown", onKey)

        return () => window.removeEventListener("keydown", onKey)
    }, [onClose])

    return (
        <div
            className="modal"
            id="mSyncRun"
            role="dialog"
            aria-modal="true"
            aria-labelledby="mSyncRunTit"
            onClick={(event) => {
                if (event.target === event.currentTarget) onClose()
            }}
        >
            <div className="dlg vr-dlg">
                <div className="secthead">
                    <h2 id="mSyncRunTit">Detalhes da sincronização</h2>
                    <button type="button" className="btn sq" onClick={onClose}>
                        Fechar
                    </button>
                </div>

                <div className="sub">
                    Período solicitado <b>{formatDay(run.startDate)}</b> a <b>{formatDay(run.endDate)}</b> ·{" "}
                    <span className={`stc ${chip.tone}`}>{chip.label}</span>
                    {run.failureCode && <> · {syncFailureLabel(run.failureCode)}</>}
                </div>

                <h3 style={{ marginTop: 16 }}>Transições</h3>
                {events.isLoading ? (
                    <div className="empty">Carregando…</div>
                ) : events.isError ? (
                    <LoadError error={events.error} what="as transições" onRetry={() => void events.refetch()} />
                ) : (
                    <div className="tbl-wrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>Quando</th>
                                    <th>Situação</th>
                                    <th>Por</th>
                                </tr>
                            </thead>
                            <tbody>
                                {(events.data?.items ?? []).map((event) => {
                                    const eventChip = runChip({ ...run, status: event.status })

                                    return (
                                        <tr key={event.id}>
                                            <td className="mono">{formatInstant(event.occurredAt)}</td>
                                            <td>
                                                <span className={`stc ${eventChip.tone}`}>{eventChip.label}</span>
                                            </td>
                                            <td>{eventActorLabel(event.actorType)}</td>
                                        </tr>
                                    )
                                })}
                                {(events.data?.items.length ?? 0) === 0 && (
                                    <tr>
                                        <td colSpan={3} className="empty">
                                            Nenhuma transição registrada.
                                        </td>
                                    </tr>
                                )}
                            </tbody>
                        </table>
                    </div>
                )}

                <h3 style={{ marginTop: 16 }}>Tentativas do Connector</h3>
                {attempts.isLoading ? (
                    <div className="empty">Carregando…</div>
                ) : attempts.isError ? (
                    <LoadError error={attempts.error} what="as tentativas" onRetry={() => void attempts.refetch()} />
                ) : (
                    <div className="tbl-wrap">
                        <table>
                            <thead>
                                <tr>
                                    <th className="r">Nº</th>
                                    <th>Situação</th>
                                    <th>Início</th>
                                    <th>Fim</th>
                                    <th>Próxima tentativa</th>
                                    <th>Falha</th>
                                </tr>
                            </thead>
                            <tbody>
                                {(attempts.data?.items ?? []).map((attempt) => (
                                    <tr key={attempt.id}>
                                        <td className="n">{attempt.attemptNumber}</td>
                                        <td>{attemptStatusLabel(attempt.status)}</td>
                                        <td className="mono">{formatInstant(attempt.startedAt)}</td>
                                        <td className="mono">{attempt.finishedAt ? formatInstant(attempt.finishedAt) : "—"}</td>
                                        <td className="mono">
                                            {attempt.nextAttemptAt ? formatInstant(attempt.nextAttemptAt) : "—"}
                                        </td>
                                        <td className="wrapcell">
                                            {syncFailureLabel(attempt.failureCode) || "—"}
                                            {attempt.diagnosticCode ? (
                                                <>
                                                    <br />
                                                    <span className="muted">{conflictDiagnosticLabel(attempt.diagnosticCode)}</span>
                                                </>
                                            ) : null}
                                        </td>
                                    </tr>
                                ))}
                                {(attempts.data?.items.length ?? 0) === 0 && (
                                    <tr>
                                        <td colSpan={6} className="empty">
                                            Nenhuma tentativa: a execução ainda não foi assumida pelo Connector.
                                        </td>
                                    </tr>
                                )}
                            </tbody>
                        </table>
                    </div>
                )}
            </div>
        </div>
    )
}
