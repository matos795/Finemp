import { useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { ApiError } from "../../../lib/api/api-client"
import { useAccountingContext } from "../accounting-context"
import {
    createClientSuccessAction,
    deleteClientSuccessAction,
    getClientSuccessResponsibleSummary,
    listClientSuccessActions,
    listClosingDecisions,
    updateClientSuccessAction,
    type ClientSuccessAction,
    type ClientSuccessActionPage,
    type ClientSuccessActionStatus,
} from "../api/client-success-api"
import { useSessionUserId } from "../hooks/use-accounting-area-queries"
import type { AccountingScreen } from "../lib/accounting-screens"
import { accountingQueryKey } from "../lib/query-keys"
import { ScreenHeader } from "./accounting-screen-page"

interface Props {
    screen: AccountingScreen
    competence: string
    baseText: string
    onCompetenceChange: (competence: string) => void
}

interface FormState {
    title: string
    description: string
    responsible: string
    status: ClientSuccessActionStatus
    startOn: string
    dueOn: string
    notes: string
    decisionId: string
}

const EMPTY: FormState = {
    title: "",
    description: "",
    responsible: "",
    status: "OPEN",
    startOn: "",
    dueOn: "",
    notes: "",
    decisionId: "",
}

const STATUS_LABEL: Record<ClientSuccessActionStatus, string> = {
    OPEN: "Aberta",
    IN_PROGRESS: "Em andamento",
    DONE: "Concluída",
    CANCELED: "Cancelada",
}

function errorMessage(error: unknown) {
    if (error instanceof ApiError) {
        if (error.status === 409) return "A ação foi alterada por outra pessoa. Atualize a lista e tente novamente."
        if (error.status === 403) return "Seu acesso não permite alterar as ações desta empresa."
        if (error.status === 400) return "Confira título, responsável, datas e observações."
    }
    return "Não foi possível salvar a ação."
}

export function ClientSuccessActionsScreen(props: Props) {
    const { company, companyGrant } = useAccountingContext()
    const queryClient = useQueryClient()
    const userId = useSessionUserId()
    const companyId = company?.companyId ?? null
    const permissions = companyGrant?.permissions ?? []
    const canRead = permissions.includes("CLIENT_SUCCESS_VIEW") || permissions.includes("CLIENT_SUCCESS_MANAGE")
    const canManage = permissions.includes("CLIENT_SUCCESS_MANAGE")

    const [status, setStatus] = useState<ClientSuccessActionStatus | "">("")
    const [responsibleInput, setResponsibleInput] = useState("")
    const [responsible, setResponsible] = useState("")
    const [page, setPage] = useState(0)
    const [editing, setEditing] = useState<ClientSuccessAction | null>(null)
    const [form, setForm] = useState<FormState>(EMPTY)
    const [formOpen, setFormOpen] = useState(false)
    const [busy, setBusy] = useState(false)
    const [mutationError, setMutationError] = useState("")

    const query = useQuery({
        queryKey: accountingQueryKey(
            userId,
            "client-success-actions",
            companyId,
            status,
            responsible,
            page,
        ),
        queryFn: () =>
            listClientSuccessActions(companyId!, {
                status,
                responsible,
                page,
                size: 50,
            }),
        enabled: Boolean(companyId && canRead),
        retry: false,
    })

    const decisionsQuery = useQuery({
        queryKey: accountingQueryKey(userId, "closing-decisions", companyId),
        queryFn: () => listClosingDecisions(companyId!),
        enabled: Boolean(companyId && canRead),
        retry: false,
    })

    const summaryQuery = useQuery({
        queryKey: accountingQueryKey(
            userId,
            "client-success-actions",
            companyId,
            "summary",
        ),
        queryFn: () => getClientSuccessResponsibleSummary(companyId!),
        enabled: Boolean(companyId && canRead),
        retry: false,
    })

    function openCreate() {
        setEditing(null)
        setForm(EMPTY)
        setMutationError("")
        setFormOpen(true)
    }

    function openEdit(item: ClientSuccessAction) {
        setEditing(item)
        setForm({
            title: item.title,
            description: item.description ?? "",
            responsible: item.responsible,
            status: item.status,
            startOn: item.startOn ?? "",
            dueOn: item.dueOn ?? "",
            notes: item.notes ?? "",
            decisionId: item.decisionId ?? "",
        })
        setMutationError("")
        setFormOpen(true)
    }

    async function refresh() {
        await queryClient.invalidateQueries({
            queryKey: accountingQueryKey(userId, "client-success-actions", companyId),
        })
    }

    function clampPage(data: ClientSuccessActionPage | undefined) {
        const nextTotalPages = data?.totalPages ?? 0
        if ((data?.items.length ?? 0) === 0 && page > 0 && page >= nextTotalPages) {
            setPage(Math.max(0, nextTotalPages - 1))
        }
    }

    async function refetchAndClamp() {
        const refreshed = await query.refetch()
        clampPage(refreshed.data)
    }

    async function save() {
        if (!companyId || !form.title.trim() || !form.responsible.trim()) return
        setBusy(true)
        setMutationError("")
        try {
            const common = {
                title: form.title.trim(),
                description: form.description.trim() || null,
                responsible: form.responsible.trim(),
                startOn: form.startOn || null,
                dueOn: form.dueOn || null,
                notes: form.notes.trim() || null,
                decisionId: form.decisionId || null,
            }
            if (editing) {
                await updateClientSuccessAction(companyId, editing.id, {
                    ...common,
                    status: form.status,
                    expectedVersion: editing.version,
                })
                await refetchAndClamp()
            } else {
                await createClientSuccessAction(companyId, common)
            }
            await refresh()
            setFormOpen(false)
        } catch (error) {
            if (error instanceof ApiError && error.status === 409 && editing) {
                const refreshed = await query.refetch()
                const current =
                    refreshed.data?.items.find((item) => item.id === editing.id) ?? null
                if (current) {
                    setEditing(current)
                    setForm({
                        title: current.title,
                        description: current.description ?? "",
                        responsible: current.responsible,
                        status: current.status,
                        startOn: current.startOn ?? "",
                        dueOn: current.dueOn ?? "",
                        notes: current.notes ?? "",
                        decisionId: current.decisionId ?? "",
                    })
                    setMutationError(
                        "Esta ação mudou enquanto você editava. Os dados atuais foram recarregados; revise e salve novamente.",
                    )
                } else {
                    setFormOpen(false)
                    setMutationError(
                        "Esta ação mudou ou não está mais disponível. A lista foi atualizada.",
                    )
                }
            } else {
                setMutationError(errorMessage(error))
            }
        } finally {
            setBusy(false)
        }
    }

    async function changeStatus(item: ClientSuccessAction, next: ClientSuccessActionStatus) {
        if (!companyId || item.status === next) return
        setBusy(true)
        setMutationError("")
        try {
            await updateClientSuccessAction(companyId, item.id, {
                title: item.title,
                description: item.description,
                responsible: item.responsible,
                status: next,
                startOn: item.startOn,
                dueOn: item.dueOn,
                notes: item.notes,
                decisionId: item.decisionId,
                expectedVersion: item.version,
            })
            await refetchAndClamp()
            await refresh()
        } catch (error) {
            setMutationError(errorMessage(error))
            await query.refetch()
        } finally {
            setBusy(false)
        }
    }

    async function remove(item: ClientSuccessAction) {
        if (!companyId || !window.confirm(`Excluir a ação "${item.title}"?`)) return
        setBusy(true)
        setMutationError("")
        try {
            await deleteClientSuccessAction(companyId, item.id, item.version)
            await refetchAndClamp()
            await refresh()
        } catch (error) {
            setMutationError(errorMessage(error))
            await query.refetch()
        } finally {
            setBusy(false)
        }
    }

    if (!company) {
        return (
            <section id="p-sucesso" className="grid" style={{ gap: 18 }} data-handoff={props.screen.handoffSection}>
                <ScreenHeader {...props} />
                <div className="panel"><div className="empty">Escolha uma empresa no filtro do cabeçalho.</div></div>
            </section>
        )
    }

    if (!canRead) {
        return (
            <section id="p-sucesso" className="grid" style={{ gap: 18 }} data-handoff={props.screen.handoffSection}>
                <div className="panel">
                    <div className="alert i">Seu acesso não inclui o acompanhamento das ações desta empresa.</div>
                </div>
            </section>
        )
    }

    const result = query.isError ? undefined : query.data

    return (
        <section id="p-sucesso" className="grid" style={{ gap: 18 }} data-handoff={props.screen.handoffSection}>
            <ScreenHeader {...props} />

            <div className="panel">
                <div className="toolbar">
                    <div className="l">
                        <h3 style={{ margin: 0 }}>Acompanhamento das Ações</h3>
                        <p className="sub" style={{ marginBottom: 0 }}>
                            Registre pendências e ações da empresa com responsável, prazo e situação. A ação pode
                            nascer de uma decisão registrada na Ata ou continuar avulsa quando não houver decisão formal.
                            A primeira fatia não cria notificações nem vínculo automático com o checklist.
                        </p>
                    </div>
                    <div className="rr">
                        {canManage ? (
                            <button type="button" className="btn primary" onClick={openCreate}>
                                Nova ação
                            </button>
                        ) : null}
                    </div>
                </div>

                <div className="filtgrid" style={{ marginTop: 14 }}>
                    <div className="f">
                        <label htmlFor="clientSuccessStatus">Situação</label>
                        <select
                            id="clientSuccessStatus"
                            value={status}
                            onChange={(event) => {
                                setStatus(event.target.value as ClientSuccessActionStatus | "")
                                setPage(0)
                            }}
                        >
                            <option value="">Todas</option>
                            <option value="OPEN">Aberta</option>
                            <option value="IN_PROGRESS">Em andamento</option>
                            <option value="DONE">Concluída</option>
                            <option value="CANCELED">Cancelada</option>
                        </select>
                    </div>
                    <div className="f">
                        <label htmlFor="clientSuccessResponsible">Responsável</label>
                        <input
                            id="clientSuccessResponsible"
                            value={responsibleInput}
                            placeholder="Nome ou equipe"
                            onChange={(event) => setResponsibleInput(event.target.value)}
                        />
                    </div>
                    <div className="f fe">
                        <label>&nbsp;</label>
                        <button
                            type="button"
                            className="btn"
                            onClick={() => {
                                setResponsible(responsibleInput.trim())
                                setPage(0)
                            }}
                        >
                            Filtrar
                        </button>
                    </div>
                </div>
                {mutationError ? <div className="alert e">{mutationError}</div> : null}
            </div>

            <div className="panel">
                <h3>Por responsável</h3>
                <p className="sub">
                    Contagens consolidadas no backend sobre todas as ações da empresa, sem depender da página atual.
                </p>
                {summaryQuery.isPending ? <div className="empty">Carregando resumo…</div> : null}
                {summaryQuery.isError ? (
                    <div className="alert e">
                        Não foi possível carregar o resumo por responsável.
                        <button type="button" className="btn sm" onClick={() => void summaryQuery.refetch()}>
                            Tentar novamente
                        </button>
                    </div>
                ) : null}
                {!summaryQuery.isPending && !summaryQuery.isError && (summaryQuery.data?.length ?? 0) === 0 ? (
                    <div className="empty">Nenhuma ação para resumir.</div>
                ) : null}
                {!summaryQuery.isError && summaryQuery.data && summaryQuery.data.length > 0 ? (
                    <div className="tbl-wrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>Responsável</th>
                                    <th>Abertas</th>
                                    <th>Em andamento</th>
                                    <th>Concluídas</th>
                                    <th>Canceladas</th>
                                    <th>Total</th>
                                </tr>
                            </thead>
                            <tbody>
                                {summaryQuery.data.map((row) => (
                                    <tr key={row.responsible}>
                                        <td><b>{row.responsible}</b></td>
                                        <td>{row.open}</td>
                                        <td>{row.inProgress}</td>
                                        <td>{row.done}</td>
                                        <td>{row.canceled}</td>
                                        <td><b>{row.total}</b></td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                ) : null}
            </div>

            <div className="panel">
                {query.isPending ? <div className="empty">Carregando ações…</div> : null}
                {query.isError ? (
                    <div className="alert e">
                        Não foi possível carregar as ações.
                        <button type="button" className="btn sm" onClick={() => void query.refetch()}>
                            Tentar novamente
                        </button>
                    </div>
                ) : null}
                {!query.isPending && !query.isError && (result?.items.length ?? 0) === 0 ? (
                    <div className="empty">Nenhuma ação encontrada.</div>
                ) : null}

                {result && result.items.length > 0 ? (
                    <div className="tbl-wrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>Ação</th>
                                    <th>Situação</th>
                                    <th>Responsável</th>
                                    <th>Início</th>
                                    <th>Prazo</th>
                                    <th>Observação</th>
                                    {canManage ? <th>Ações</th> : null}
                                </tr>
                            </thead>
                            <tbody>
                                {result.items.map((item) => (
                                    <tr key={item.id}>
                                        <td className="wrapcell">
                                            <b>{item.title}</b>
                                            {item.description ? <div className="muted">{item.description}</div> : null}
                                            {item.decisionObjective ? <div className="muted">Ata: {item.decisionObjective}</div> : null}
                                        </td>
                                        <td><span className="tag">{STATUS_LABEL[item.status]}</span></td>
                                        <td>{item.responsible}</td>
                                        <td className="mono">{item.startOn ?? "—"}</td>
                                        <td className="mono">{item.dueOn ?? "—"}</td>
                                        <td className="wrapcell">{item.notes ?? "—"}</td>
                                        {canManage ? (
                                            <td>
                                                <div className="tools">
                                                    {item.status !== "DONE" ? (
                                                        <button
                                                            type="button"
                                                            className="btn sm primary"
                                                            disabled={busy}
                                                            onClick={() => void changeStatus(item, "DONE")}
                                                        >
                                                            Concluir
                                                        </button>
                                                    ) : (
                                                        <button
                                                            type="button"
                                                            className="btn sm"
                                                            disabled={busy}
                                                            onClick={() => void changeStatus(item, "OPEN")}
                                                        >
                                                            Reabrir
                                                        </button>
                                                    )}
                                                    <button type="button" className="btn sm" disabled={busy} onClick={() => openEdit(item)}>
                                                        Editar
                                                    </button>
                                                    <button type="button" className="btn sm danger" disabled={busy} onClick={() => void remove(item)}>
                                                        Excluir
                                                    </button>
                                                </div>
                                            </td>
                                        ) : null}
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                ) : null}

                {result && result.totalPages > 1 ? (
                    <div className="actions">
                        <button
                            type="button"
                            className="btn"
                            disabled={query.isFetching || page === 0}
                            onClick={() => setPage((current) => Math.max(0, current - 1))}
                        >
                            Anterior
                        </button>
                        <span className="sub">Página {result.page + 1} de {result.totalPages}</span>
                        <button
                            type="button"
                            className="btn"
                            disabled={query.isFetching || page + 1 >= result.totalPages}
                            onClick={() => setPage((current) => current + 1)}
                        >
                            Próxima
                        </button>
                    </div>
                ) : null}
            </div>

            {formOpen ? (
                <div
                    className="modal"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="clientSuccessActionDialogTitle"
                    onClick={(event) => {
                        if (!busy && event.target === event.currentTarget) setFormOpen(false)
                    }}
                >
                    <div className="dlg">
                        <h2 id="clientSuccessActionDialogTitle">{editing ? "Editar ação" : "Nova ação"}</h2>
                        <div className="filtgrid" style={{ marginBottom: 18 }}>
                            <div className="f">
                                <label htmlFor="clientSuccessTitle">Título</label>
                                <input
                                    id="clientSuccessTitle"
                                    maxLength={240}
                                    value={form.title}
                                    onChange={(event) => setForm((current) => ({ ...current, title: event.target.value }))}
                                />
                            </div>
                            <div className="f">
                                <label htmlFor="clientSuccessResponsibleEdit">Responsável</label>
                                <input
                                    id="clientSuccessResponsibleEdit"
                                    maxLength={160}
                                    value={form.responsible}
                                    onChange={(event) =>
                                        setForm((current) => ({ ...current, responsible: event.target.value }))
                                    }
                                />
                            </div>
                            {editing ? (
                                <div className="f">
                                    <label htmlFor="clientSuccessActionStatusEdit">Situação</label>
                                    <select
                                        id="clientSuccessActionStatusEdit"
                                        value={form.status}
                                        onChange={(event) =>
                                            setForm((current) => ({
                                                ...current,
                                                status: event.target.value as ClientSuccessActionStatus,
                                            }))
                                        }
                                    >
                                        <option value="OPEN">Aberta</option>
                                        <option value="IN_PROGRESS">Em andamento</option>
                                        <option value="DONE">Concluída</option>
                                        <option value="CANCELED">Cancelada</option>
                                    </select>
                                </div>
                            ) : null}
                            <div className="f">
                                <label htmlFor="clientSuccessStart">Início</label>
                                <input
                                    id="clientSuccessStart"
                                    type="date"
                                    value={form.startOn}
                                    onChange={(event) => setForm((current) => ({ ...current, startOn: event.target.value }))}
                                />
                            </div>
                            <div className="f">
                                <label htmlFor="clientSuccessDue">Prazo</label>
                                <input
                                    id="clientSuccessDue"
                                    type="date"
                                    value={form.dueOn}
                                    onChange={(event) => setForm((current) => ({ ...current, dueOn: event.target.value }))}
                                />
                            </div>
                            <div className="f fe">
                                <label htmlFor="clientSuccessDecision">Decisão da Ata (opcional)</label>
                                <select
                                    id="clientSuccessDecision"
                                    value={form.decisionId}
                                    onChange={(event) => setForm((current) => ({ ...current, decisionId: event.target.value }))}
                                >
                                    <option value="">Ação avulsa</option>
                                    {(decisionsQuery.data ?? []).map((decision) => (
                                        <option key={decision.id} value={decision.id}>
                                            {decision.decisionOn} · {decision.objective}
                                        </option>
                                    ))}
                                </select>
                            </div>
                            <div className="f fe">
                                <label htmlFor="clientSuccessDescription">Descrição</label>
                                <textarea
                                    id="clientSuccessDescription"
                                    maxLength={5000}
                                    value={form.description}
                                    onChange={(event) =>
                                        setForm((current) => ({ ...current, description: event.target.value }))
                                    }
                                />
                            </div>
                            <div className="f fe">
                                <label htmlFor="clientSuccessNotes">Observações</label>
                                <textarea
                                    id="clientSuccessNotes"
                                    maxLength={5000}
                                    value={form.notes}
                                    onChange={(event) => setForm((current) => ({ ...current, notes: event.target.value }))}
                                />
                            </div>
                        </div>
                        {mutationError ? <div className="alert e">{mutationError}</div> : null}
                        <div className="actions">
                            <button type="button" className="btn" disabled={busy} onClick={() => setFormOpen(false)}>
                                Cancelar
                            </button>
                            <button
                                type="button"
                                className="btn primary"
                                disabled={busy || !form.title.trim() || !form.responsible.trim()}
                                onClick={() => void save()}
                            >
                                {busy ? "Salvando…" : "Salvar"}
                            </button>
                        </div>
                    </div>
                </div>
            ) : null}
        </section>
    )
}
