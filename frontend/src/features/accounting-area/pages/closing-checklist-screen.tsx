import { useMemo, useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { ApiError } from "../../../lib/api/api-client"
import { useAccountingContext } from "../accounting-context"
import {
    createClosingChecklistItem,
    deleteClosingChecklistItem,
    listClosingChecklist,
    updateClosingChecklistItem,
    type ClosingChecklistItem,
    type ClosingChecklistStatus,
} from "../api/closing-checklist-api"
import { useSessionUserId } from "../hooks/use-accounting-area-queries"
import type { AccountingScreen } from "../lib/accounting-screens"
import { accountingQueryKey } from "../lib/query-keys"
import { ScreenHeader } from "./accounting-screen-page"

interface ClosingChecklistScreenProps {
    screen: AccountingScreen
    competence: string
    baseText: string
    onCompetenceChange: (competence: string) => void
}

interface FormState {
    title: string
    status: ClosingChecklistStatus
    responsible: string
    notes: string
}

const EMPTY_FORM: FormState = {
    title: "",
    status: "PENDING",
    responsible: "",
    notes: "",
}

const STATUS_LABEL: Record<ClosingChecklistStatus, string> = {
    PENDING: "Pendente",
    DONE: "Concluído",
    NOT_APPLICABLE: "Não se aplica",
}

function describeMutationError(error: unknown) {
    if (error instanceof ApiError) {
        if (error.status === 409) {
            return "Este item foi alterado por outra pessoa. Atualize o checklist e tente novamente."
        }
        if (error.status === 403) {
            return "Seu acesso não permite alterar o checklist desta empresa."
        }
        if (error.status === 400) {
            return "Confira o item, responsável e observação antes de salvar."
        }
    }

    return "Não foi possível salvar o checklist."
}

export function ClosingChecklistScreen(props: ClosingChecklistScreenProps) {
    const { company, companyGrant } = useAccountingContext()
    const queryClient = useQueryClient()
    const userId = useSessionUserId()
    const companyId = company?.companyId ?? null
    const permissions = companyGrant?.permissions ?? []
    const canRead =
        permissions.includes("CLOSING_CHECKLIST_VIEW") ||
        permissions.includes("CLOSING_CHECKLIST_MANAGE")
    const canManage = permissions.includes("CLOSING_CHECKLIST_MANAGE")

    const [formOpen, setFormOpen] = useState(false)
    const [editing, setEditing] = useState<ClosingChecklistItem | null>(null)
    const [form, setForm] = useState<FormState>(EMPTY_FORM)
    const [busy, setBusy] = useState(false)
    const [mutationError, setMutationError] = useState("")

    const queryKey = accountingQueryKey(userId, "closing-checklist", companyId, props.competence)
    const query = useQuery({
        queryKey,
        queryFn: () => listClosingChecklist(companyId!, props.competence),
        enabled: Boolean(companyId && canRead),
        retry: false,
    })

    const summary = useMemo(() => {
        const items = query.isError ? [] : (query.data ?? [])
        return {
            total: items.length,
            pending: items.filter((item) => item.status === "PENDING").length,
            done: items.filter((item) => item.status === "DONE").length,
            notApplicable: items.filter((item) => item.status === "NOT_APPLICABLE").length,
        }
    }, [query.data])

    function openCreate() {
        setEditing(null)
        setForm(EMPTY_FORM)
        setMutationError("")
        setFormOpen(true)
    }

    function openEdit(item: ClosingChecklistItem) {
        setEditing(item)
        setForm({
            title: item.title,
            status: item.status,
            responsible: item.responsible ?? "",
            notes: item.notes ?? "",
        })
        setMutationError("")
        setFormOpen(true)
    }

    async function refresh() {
        await queryClient.invalidateQueries({
            queryKey: accountingQueryKey(userId, "closing-checklist", companyId),
        })
    }

    async function save() {
        if (!companyId || !form.title.trim()) return

        setBusy(true)
        setMutationError("")

        try {
            if (editing) {
                await updateClosingChecklistItem(companyId, editing.id, {
                    title: form.title.trim(),
                    status: form.status,
                    responsible: form.responsible.trim() || null,
                    notes: form.notes.trim() || null,
                    expectedVersion: editing.version,
                })
            } else {
                await createClosingChecklistItem(companyId, {
                    competence: props.competence,
                    title: form.title.trim(),
                    responsible: form.responsible.trim() || null,
                    notes: form.notes.trim() || null,
                })
            }

            await refresh()
            setFormOpen(false)
        } catch (error) {
            if (error instanceof ApiError && error.status === 409 && editing) {
                const refreshed = await query.refetch()
                const current = refreshed.data?.find((item) => item.id === editing.id) ?? null
                if (current) {
                    setEditing(current)
                    setForm({
                        title: current.title,
                        status: current.status,
                        responsible: current.responsible ?? "",
                        notes: current.notes ?? "",
                    })
                    setMutationError(
                        "Este item mudou enquanto você editava. Os dados atuais foram recarregados; revise e salve novamente.",
                    )
                } else {
                    setFormOpen(false)
                    setMutationError(
                        "Este item mudou ou não está mais disponível. A lista foi atualizada.",
                    )
                }
            } else {
                setMutationError(describeMutationError(error))
            }
        } finally {
            setBusy(false)
        }
    }

    async function setStatus(item: ClosingChecklistItem, status: ClosingChecklistStatus) {
        if (!companyId || item.status === status) return

        setBusy(true)
        setMutationError("")

        try {
            await updateClosingChecklistItem(companyId, item.id, {
                title: item.title,
                status,
                responsible: item.responsible,
                notes: item.notes,
                expectedVersion: item.version,
            })
            await refresh()
        } catch (error) {
            setMutationError(describeMutationError(error))
            await query.refetch()
        } finally {
            setBusy(false)
        }
    }

    async function remove(item: ClosingChecklistItem) {
        if (!companyId || !window.confirm(`Excluir o item "${item.title}" deste mês?`)) return

        setBusy(true)
        setMutationError("")

        try {
            await deleteClosingChecklistItem(companyId, item.id, item.version)
            await refresh()
        } catch (error) {
            setMutationError(describeMutationError(error))
            await query.refetch()
        } finally {
            setBusy(false)
        }
    }

    if (!company) {
        return (
            <section id="p-checklist" className="grid" style={{ gap: 18 }} data-handoff={props.screen.handoffSection}>
                <ScreenHeader {...props} />
                <div className="panel">
                    <div className="empty">Escolha uma empresa no filtro do cabeçalho.</div>
                </div>
            </section>
        )
    }

    if (!canRead) {
        return (
            <section id="p-checklist" className="grid" style={{ gap: 18 }} data-handoff={props.screen.handoffSection}>
                <div className="panel">
                    <div className="alert i">Seu acesso não inclui o checklist de fechamento desta empresa.</div>
                </div>
            </section>
        )
    }

    return (
        <section id="p-checklist" className="grid" style={{ gap: 18 }} data-handoff={props.screen.handoffSection}>
            <ScreenHeader {...props} />

            <div className="panel">
                <div className="toolbar">
                    <div className="l">
                        <h3 style={{ margin: 0 }}>Análise de fechamento contábil</h3>
                        <p className="sub" style={{ marginBottom: 0 }}>
                            Checklist mensal persistido de {company.legalName}. Concluir todos os itens não fecha
                            automaticamente a competência.
                        </p>
                    </div>
                    <div className="rr">
                        <label>
                            Competência{" "}
                            <input
                                type="month"
                                className="search"
                                value={props.competence}
                                onChange={(event) => event.target.value && props.onCompetenceChange(event.target.value)}
                            />
                        </label>
                        {canManage ? (
                            <button type="button" className="btn" onClick={openCreate}>
                                Novo item
                            </button>
                        ) : null}
                    </div>
                </div>

                <div className="cards" style={{ marginTop: 14 }}>
                    <div className="card">
                        <span className="lab">Itens</span>
                        <span className="val">{summary.total}</span>
                    </div>
                    <div className="card">
                        <span className="lab">Pendentes</span>
                        <span className="val">{summary.pending}</span>
                    </div>
                    <div className="card">
                        <span className="lab">Concluídos</span>
                        <span className="val">{summary.done}</span>
                    </div>
                    <div className="card">
                        <span className="lab">Não se aplica</span>
                        <span className="val">{summary.notApplicable}</span>
                    </div>
                </div>

                {mutationError ? <div className="alert e" style={{ marginTop: 12 }}>{mutationError}</div> : null}
            </div>

            <div className="panel">
                {query.isPending ? <div className="empty">Carregando checklist…</div> : null}
                {query.isError ? (
                    <div className="alert e">
                        Não foi possível carregar o checklist desta competência.
                        <button type="button" className="btn sec sm" onClick={() => void query.refetch()}>
                            Tentar novamente
                        </button>
                    </div>
                ) : null}
                {!query.isPending && !query.isError && (query.data?.length ?? 0) === 0 ? (
                    <div className="empty">
                        Nenhum item cadastrado para {props.competence}. O FINEMP não cria itens automaticamente
                        enquanto o catálogo padrão não estiver homologado.
                    </div>
                ) : null}

                {!query.isError && query.data && query.data.length > 0 ? (
                    <div className="tbl-wrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>Item</th>
                                    <th>Situação</th>
                                    <th>Responsável</th>
                                    <th>Observação</th>
                                    {canManage ? <th>Ações</th> : null}
                                </tr>
                            </thead>
                            <tbody>
                                {query.data.map((item) => (
                                    <tr key={item.id}>
                                        <td className="wrapcell"><b>{item.title}</b></td>
                                        <td>
                                            <span className={
                                                item.status === "DONE"
                                                    ? "tag ok"
                                                    : item.status === "PENDING"
                                                      ? "tag pend"
                                                      : "tag est"
                                            }>
                                                {STATUS_LABEL[item.status]}
                                            </span>
                                        </td>
                                        <td>{item.responsible ?? "—"}</td>
                                        <td className="wrapcell">{item.notes ?? "—"}</td>
                                        {canManage ? (
                                            <td>
                                                <div className="tools">
                                                    {item.status !== "DONE" ? (
                                                        <button
                                                            type="button"
                                                            className="btn ok sm"
                                                            disabled={busy}
                                                            onClick={() => void setStatus(item, "DONE")}
                                                        >
                                                            Concluir
                                                        </button>
                                                    ) : (
                                                        <button
                                                            type="button"
                                                            className="btn sec sm"
                                                            disabled={busy}
                                                            onClick={() => void setStatus(item, "PENDING")}
                                                        >
                                                            Reabrir
                                                        </button>
                                                    )}
                                                    {item.status !== "NOT_APPLICABLE" ? (
                                                        <button
                                                            type="button"
                                                            className="btn sec sm"
                                                            disabled={busy}
                                                            onClick={() => void setStatus(item, "NOT_APPLICABLE")}
                                                        >
                                                            N/A
                                                        </button>
                                                    ) : null}
                                                    <button type="button" className="btn sec sm" disabled={busy} onClick={() => openEdit(item)}>
                                                        Editar
                                                    </button>
                                                    <button type="button" className="btn danger sm" disabled={busy} onClick={() => void remove(item)}>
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
            </div>

            <div className="panel">
                <h3>Suportes dos saldos</h3>
                <div className="alert i">
                    Anexos e evidências documentais ainda não estão habilitados nesta primeira fatia. O item pode
                    registrar observação textual; o vínculo seguro de arquivos será entregue separadamente (#874).
                </div>
            </div>

            {formOpen ? (
                <div
                    className="modal"
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="closingChecklistDialogTitle"
                    onClick={(event) => {
                        if (!busy && event.target === event.currentTarget) setFormOpen(false)
                    }}
                >
                    <div className="dlg">
                        <h2 id="closingChecklistDialogTitle">{editing ? "Editar item" : "Novo item do checklist"}</h2>

                        <div className="filtgrid" style={{ marginBottom: 18 }}>
                            <div className="f">
                                <label htmlFor="closingChecklistTitle">Item</label>
                                <input
                                    id="closingChecklistTitle"
                                    maxLength={240}
                                    value={form.title}
                                    onChange={(event) =>
                                        setForm((current) => ({ ...current, title: event.target.value }))
                                    }
                                />
                            </div>

                            {editing ? (
                                <div className="f">
                                    <label htmlFor="closingChecklistStatus">Situação</label>
                                    <select
                                        id="closingChecklistStatus"
                                        value={form.status}
                                        onChange={(event) =>
                                            setForm((current) => ({
                                                ...current,
                                                status: event.target.value as ClosingChecklistStatus,
                                            }))
                                        }
                                    >
                                        <option value="PENDING">Pendente</option>
                                        <option value="DONE">Concluído</option>
                                        <option value="NOT_APPLICABLE">Não se aplica</option>
                                    </select>
                                </div>
                            ) : null}

                            <div className="f">
                                <label htmlFor="closingChecklistResponsible">Responsável</label>
                                <input
                                    id="closingChecklistResponsible"
                                    maxLength={160}
                                    value={form.responsible}
                                    onChange={(event) =>
                                        setForm((current) => ({ ...current, responsible: event.target.value }))
                                    }
                                />
                            </div>

                            <div className="f fe">
                                <label htmlFor="closingChecklistNotes">Observação</label>
                                <textarea
                                    id="closingChecklistNotes"
                                    maxLength={5000}
                                    value={form.notes}
                                    onChange={(event) =>
                                        setForm((current) => ({ ...current, notes: event.target.value }))
                                    }
                                />
                            </div>
                        </div>

                        {mutationError ? <div className="alert e">{mutationError}</div> : null}

                        <div className="actions">
                            <button
                                type="button"
                                className="btn"
                                disabled={busy}
                                onClick={() => setFormOpen(false)}
                            >
                                Cancelar
                            </button>
                            <button
                                type="button"
                                className="btn primary"
                                disabled={busy || !form.title.trim()}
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
