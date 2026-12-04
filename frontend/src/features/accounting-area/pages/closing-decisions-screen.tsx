import { useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { ApiError } from "../../../lib/api/api-client"
import { useAccountingContext } from "../accounting-context"
import {
    createClosingDecision,
    deleteClosingDecision,
    listClosingDecisions,
    updateClosingDecision,
    type ClosingDecision,
    type ClosingDecisionStatus,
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
    decisionOn: string
    objective: string
    responsible: string
    status: ClosingDecisionStatus
    startOn: string
    endOn: string
    notes: string
}

const STATUS_LABEL: Record<ClosingDecisionStatus, string> = {
    OPEN: "Aberta",
    DONE: "Concluída",
    CANCELED: "Cancelada",
}

function todayLocal() {
    const now = new Date()
    const local = new Date(now.getTime() - now.getTimezoneOffset() * 60_000)
    return local.toISOString().slice(0, 10)
}

function emptyForm(): FormState {
    return {
        decisionOn: todayLocal(),
        objective: "",
        responsible: "",
        status: "OPEN",
        startOn: "",
        endOn: "",
        notes: "",
    }
}

function errorMessage(error: unknown) {
    if (error instanceof ApiError) {
        if (error.status === 409) return "A decisão mudou ou ainda possui ações vinculadas. Atualize a tela e tente novamente."
        if (error.status === 403) return "Seu acesso não permite alterar a Ata desta empresa."
        if (error.status === 400) return "Confira data, objetivo, período e observações."
    }
    return "Não foi possível salvar a decisão."
}

export function ClosingDecisionsScreen(props: Props) {
    const { company, companyGrant } = useAccountingContext()
    const queryClient = useQueryClient()
    const userId = useSessionUserId()
    const companyId = company?.companyId ?? null
    const permissions = companyGrant?.permissions ?? []
    const canRead = permissions.includes("CLIENT_SUCCESS_VIEW") || permissions.includes("CLIENT_SUCCESS_MANAGE")
    const canManage = permissions.includes("CLIENT_SUCCESS_MANAGE")

    const [editing, setEditing] = useState<ClosingDecision | null>(null)
    const [form, setForm] = useState<FormState>(emptyForm)
    const [formOpen, setFormOpen] = useState(false)
    const [busy, setBusy] = useState(false)
    const [message, setMessage] = useState("")

    const queryKey = accountingQueryKey(userId, "closing-decisions", companyId)
    const query = useQuery({
        queryKey,
        queryFn: () => listClosingDecisions(companyId!),
        enabled: Boolean(companyId && canRead),
        retry: false,
    })

    function openCreate() {
        setEditing(null)
        setForm(emptyForm())
        setMessage("")
        setFormOpen(true)
    }

    function openEdit(item: ClosingDecision) {
        setEditing(item)
        setForm({
            decisionOn: item.decisionOn,
            objective: item.objective,
            responsible: item.responsible ?? "",
            status: item.status,
            startOn: item.startOn ?? "",
            endOn: item.endOn ?? "",
            notes: item.notes ?? "",
        })
        setMessage("")
        setFormOpen(true)
    }

    async function refresh() {
        await queryClient.invalidateQueries({ queryKey })
        await queryClient.invalidateQueries({
            queryKey: accountingQueryKey(userId, "client-success-actions", companyId),
        })
    }

    async function save() {
        if (!companyId || !form.decisionOn || !form.objective.trim()) return
        setBusy(true)
        setMessage("")
        try {
            const common = {
                decisionOn: form.decisionOn,
                objective: form.objective.trim(),
                responsible: form.responsible.trim() || null,
                startOn: form.startOn || null,
                endOn: form.endOn || null,
                notes: form.notes.trim() || null,
            }
            if (editing) {
                await updateClosingDecision(companyId, editing.id, {
                    ...common,
                    status: form.status,
                    expectedVersion: editing.version,
                })
            } else {
                await createClosingDecision(companyId, common)
            }
            await refresh()
            setFormOpen(false)
        } catch (error) {
            setMessage(errorMessage(error))
            if (error instanceof ApiError && error.status === 409) await query.refetch()
        } finally {
            setBusy(false)
        }
    }

    async function remove(item: ClosingDecision) {
        if (!companyId || !window.confirm(`Excluir a decisão "${item.objective}"?`)) return
        setBusy(true)
        setMessage("")
        try {
            await deleteClosingDecision(companyId, item.id, item.version)
            await refresh()
        } catch (error) {
            setMessage(errorMessage(error))
            await query.refetch()
        } finally {
            setBusy(false)
        }
    }

    if (!company) {
        return (
            <section className="grid" style={{ gap: 18 }} data-handoff={props.screen.handoffSection}>
                <ScreenHeader {...props} />
                <div className="panel"><div className="empty">Escolha uma empresa no filtro do cabeçalho.</div></div>
            </section>
        )
    }

    if (!canRead) {
        return (
            <section className="grid" style={{ gap: 18 }} data-handoff={props.screen.handoffSection}>
                <div className="panel"><div className="alert i">Seu acesso não inclui a Ata de Decisões desta empresa.</div></div>
            </section>
        )
    }

    return (
        <section className="grid" style={{ gap: 18 }} data-handoff={props.screen.handoffSection}>
            <ScreenHeader {...props} />
            <div className="panel">
                <div className="toolbar">
                    <div className="l">
                        <h3 style={{ margin: 0 }}>Ata de Decisões</h3>
                        <p className="sub" style={{ marginBottom: 0 }}>
                            Registre decisões e objetivos acordados. Uma decisão pode originar várias ações; ações avulsas continuam permitidas.
                        </p>
                    </div>
                    {canManage ? <button type="button" className="btn primary" onClick={openCreate}>Nova decisão</button> : null}
                </div>
                {message ? <div className="alert e">{message}</div> : null}
            </div>

            <div className="panel">
                {query.isPending ? <div className="empty">Carregando decisões…</div> : null}
                {query.isError ? <div className="alert e">Não foi possível carregar a Ata.</div> : null}
                {!query.isPending && !query.isError && (query.data?.length ?? 0) === 0 ? (
                    <div className="empty">Nenhuma decisão registrada.</div>
                ) : null}
                {query.data && query.data.length > 0 ? (
                    <div className="tbl-wrap">
                        <table>
                            <thead><tr><th>Data</th><th>Objetivo</th><th>Situação</th><th>Responsável</th><th>Início</th><th>Fim</th><th>Observações</th>{canManage ? <th>Ações</th> : null}</tr></thead>
                            <tbody>
                                {query.data.map((item) => (
                                    <tr key={item.id}>
                                        <td className="mono">{item.decisionOn}</td>
                                        <td className="wrapcell"><b>{item.objective}</b></td>
                                        <td><span className="tag">{STATUS_LABEL[item.status]}</span></td>
                                        <td>{item.responsible ?? "—"}</td>
                                        <td className="mono">{item.startOn ?? "—"}</td>
                                        <td className="mono">{item.endOn ?? "—"}</td>
                                        <td className="wrapcell">{item.notes ?? "—"}</td>
                                        {canManage ? <td><div className="tools">
                                            <button type="button" className="btn sm" disabled={busy} onClick={() => openEdit(item)}>Editar</button>
                                            <button type="button" className="btn sm danger" disabled={busy} onClick={() => void remove(item)}>Excluir</button>
                                        </div></td> : null}
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                ) : null}
            </div>

            {formOpen ? (
                <div className="modal" role="dialog" aria-modal="true" aria-labelledby="closingDecisionDialogTitle" onClick={(event) => {
                    if (!busy && event.target === event.currentTarget) setFormOpen(false)
                }}>
                    <div className="dlg">
                        <h2 id="closingDecisionDialogTitle">{editing ? "Editar decisão" : "Nova decisão"}</h2>
                        <div className="filtgrid" style={{ marginBottom: 18 }}>
                            <div className="f"><label htmlFor="decisionOn">Data da decisão</label><input id="decisionOn" type="date" value={form.decisionOn} onChange={(e) => setForm((x) => ({ ...x, decisionOn: e.target.value }))} /></div>
                            <div className="f"><label htmlFor="decisionResponsible">Responsável</label><input id="decisionResponsible" maxLength={160} value={form.responsible} onChange={(e) => setForm((x) => ({ ...x, responsible: e.target.value }))} /></div>
                            {editing ? <div className="f"><label htmlFor="decisionStatus">Situação</label><select id="decisionStatus" value={form.status} onChange={(e) => setForm((x) => ({ ...x, status: e.target.value as ClosingDecisionStatus }))}><option value="OPEN">Aberta</option><option value="DONE">Concluída</option><option value="CANCELED">Cancelada</option></select></div> : null}
                            <div className="f"><label htmlFor="decisionStart">Início</label><input id="decisionStart" type="date" value={form.startOn} onChange={(e) => setForm((x) => ({ ...x, startOn: e.target.value }))} /></div>
                            <div className="f"><label htmlFor="decisionEnd">Fim</label><input id="decisionEnd" type="date" value={form.endOn} onChange={(e) => setForm((x) => ({ ...x, endOn: e.target.value }))} /></div>
                            <div className="f fe"><label htmlFor="decisionObjective">Objetivo / decisão</label><textarea id="decisionObjective" maxLength={500} value={form.objective} onChange={(e) => setForm((x) => ({ ...x, objective: e.target.value }))} /></div>
                            <div className="f fe"><label htmlFor="decisionNotes">Observações</label><textarea id="decisionNotes" maxLength={5000} value={form.notes} onChange={(e) => setForm((x) => ({ ...x, notes: e.target.value }))} /></div>
                        </div>
                        {message ? <div className="alert e">{message}</div> : null}
                        <div className="actions">
                            <button type="button" className="btn" disabled={busy} onClick={() => setFormOpen(false)}>Cancelar</button>
                            <button type="button" className="btn primary" disabled={busy || !form.decisionOn || !form.objective.trim()} onClick={() => void save()}>{busy ? "Salvando…" : "Salvar"}</button>
                        </div>
                    </div>
                </div>
            ) : null}
        </section>
    )
}
