import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import {
    getSourceSyncSchedule,
    saveSourceSyncSchedule,
    type AccountingSyncSchedule,
} from "../api/accounting-area-api"
import { useSessionUserId } from "../hooks/use-accounting-area-queries"
import { formatInstant } from "../lib/accounting-v2"
import { accountingQueryKey } from "../lib/query-keys"

const DEFAULT_TIME = "20:00"
const DEFAULT_ZONE = "America/Sao_Paulo"

function scheduleMessage(status: number | null | undefined) {
    if (status === 403) return "Sem permissão para configurar a sincronização programada."
    if (status === 409) return "A configuração mudou em outra sessão. Recarregue e tente novamente."

    return "Não foi possível salvar a sincronização programada."
}

export function SyncSchedulePanel({
    sourceId,
    sourceActive,
}: {
    sourceId: string
    sourceActive: boolean
}) {
    const userId = useSessionUserId()
    const schedule = useQuery({
        queryKey: accountingQueryKey(userId, "sync-schedule", sourceId),
        queryFn: () => getSourceSyncSchedule(sourceId),
        retry: false,
    })

    if (schedule.isLoading) {
        return (
            <div className="panel">
                <h3>Sincronização programada</h3>
                <div className="empty">Carregando configuração…</div>
            </div>
        )
    }

    if (schedule.isError) {
        return (
            <div className="panel">
                <h3>Sincronização programada</h3>
                <div className="empty">
                    {apiErrorStatus(schedule.error) === 403
                        ? "Sem acesso à configuração desta fonte."
                        : "Não foi possível carregar a sincronização programada."}{" "}
                    <button type="button" className="lnk" onClick={() => void schedule.refetch()}>
                        Tentar de novo
                    </button>
                </div>
            </div>
        )
    }

    const current = schedule.data ?? {
        accountingSourceId: sourceId,
        configured: false,
        enabled: false,
        localTime: null,
        zoneId: null,
        windowStrategy: "CURRENT_MONTH_TO_TODAY" as const,
        nextRunAt: null,
        lastEnqueuedAt: null,
        version: null,
    }

    return (
        <SyncScheduleForm
            key={`${sourceId}:${current.version ?? "new"}`}
            sourceId={sourceId}
            sourceActive={sourceActive}
            current={current}
            onReload={() => schedule.refetch()}
        />
    )
}

function SyncScheduleForm({
    sourceId,
    sourceActive,
    current,
    onReload,
}: {
    sourceId: string
    sourceActive: boolean
    current: AccountingSyncSchedule
    onReload: () => Promise<unknown>
}) {
    const userId = useSessionUserId()
    const queryClient = useQueryClient()
    const [enabled, setEnabled] = useState(current.enabled)
    const [localTime, setLocalTime] = useState(current.localTime ?? DEFAULT_TIME)
    const [zoneId, setZoneId] = useState(current.zoneId ?? DEFAULT_ZONE)
    const [message, setMessage] = useState<{ text: string; error: boolean } | null>(null)

    const save = useMutation({
        mutationFn: (submitted: {
            sourceId: string
            enabled: boolean
            localTime: string
            zoneId: string
            expectedVersion: number | null
        }) =>
            saveSourceSyncSchedule(submitted.sourceId, {
                enabled: submitted.enabled,
                localTime: submitted.localTime,
                zoneId: submitted.zoneId,
                expectedVersion: submitted.expectedVersion,
            }),
        onSuccess: async (saved, submitted) => {
            queryClient.setQueryData<AccountingSyncSchedule>(
                accountingQueryKey(userId, "sync-schedule", submitted.sourceId),
                saved,
            )
            setMessage({
                text: saved.enabled
                    ? "Sincronização programada atualizada."
                    : "Sincronização programada desativada.",
                error: false,
            })
            await queryClient.invalidateQueries({ queryKey: accountingQueryKey(userId, "sync-status") })
        },
        onError: async (error) => {
            const status = apiErrorStatus(error)
            setMessage({ text: scheduleMessage(status), error: true })

            if (status === 409) {
                await onReload()
            }
        },
    })

    const invalid = localTime === "" || zoneId.trim() === "" || (enabled && !sourceActive)

    return (
        <div className="panel">
            <div className="toolbar">
                <div className="l">
                    <div>
                        <h3 style={{ margin: 0 }}>Sincronização programada</h3>
                        <p className="sub" style={{ margin: "4px 0 0" }}>
                            O FINEMP solicita automaticamente uma sincronização do primeiro dia do mês até o dia atual.
                            Se o Connector estiver offline, o pedido fica aguardando até ele voltar.
                        </p>
                    </div>
                </div>
            </div>

            <div className="cf-bar no-print" style={{ marginTop: 12 }}>
                <label>
                    <input
                        type="checkbox"
                        checked={enabled}
                        disabled={!sourceActive || save.isPending}
                        onChange={(event) => setEnabled(event.target.checked)}
                    />{" "}
                    Ativada
                </label>
                <label>
                    Horário{" "}
                    <input
                        type="time"
                        className="search"
                        value={localTime}
                        disabled={save.isPending}
                        onChange={(event) => setLocalTime(event.target.value)}
                    />
                </label>
                <label>
                    Fuso horário{" "}
                    <input
                        type="text"
                        className="search"
                        value={zoneId}
                        disabled={save.isPending}
                        onChange={(event) => setZoneId(event.target.value)}
                        placeholder={DEFAULT_ZONE}
                    />
                </label>
                <button
                    type="button"
                    className="btn primary sq"
                    disabled={invalid || save.isPending}
                    onClick={() => {
                        setMessage(null)
                        save.mutate({
                            sourceId,
                            enabled,
                            localTime,
                            zoneId: zoneId.trim(),
                            expectedVersion: current.version,
                        })
                    }}
                >
                    {save.isPending ? "Salvando…" : "Salvar programação"}
                </button>
            </div>

            {!sourceActive && (
                <div className="warnbar" role="status">
                    A fonte está inativa. Reative-a antes de habilitar a sincronização programada.
                </div>
            )}

            <div className="ctb-cov" style={{ marginTop: 12 }}>
                <span className="ctb-cov-l">Período automático</span>
                <span className="ctb-cov-v">Do primeiro dia do mês até hoje</span>
            </div>
            <div className="ctb-cov">
                <span className="ctb-cov-l">Próxima execução prevista</span>
                <span className="ctb-cov-v">
                    {current.configured && current.enabled && current.nextRunAt
                        ? formatInstant(current.nextRunAt)
                        : "—"}
                </span>
            </div>
            <div className="ctb-cov">
                <span className="ctb-cov-l">Última solicitação automática</span>
                <span className="ctb-cov-v">
                    {current.lastEnqueuedAt ? formatInstant(current.lastEnqueuedAt) : "Nenhuma"}
                </span>
            </div>

            <p className="sub" style={{ marginTop: 10 }}>
                A sincronização manual continua disponível e usa o mesmo pipeline de SyncRun/Connector.
                Salvar esta configuração não inicia uma sincronização imediatamente.
            </p>

            {message && (
                <div className={message.error ? "warnbar" : "sub"} role="status">
                    {message.text}
                </div>
            )}
        </div>
    )
}
