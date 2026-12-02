import { useRef, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Modal } from "../../../components/finemp/modal"
import { Pager } from "../../../components/finemp/pager"
import { apiErrorCode, apiErrorStatus } from "../../../lib/api/api-errors"
import { formatExactCurrency } from "../../../lib/formatters/decimal"
import {
    createFinancialWithholding,
    deleteFinancialWithholding,
    listFinancialWithholdingHistory,
    listFinancialWithholdings,
    updateFinancialWithholding,
} from "../api/financial-withholdings-api"
import {
    emptyFinancialWithholdingForm,
    toWithholdingValues,
    validateWithholdingForm,
    withholdingFormFrom,
    type FinancialWithholdingForm,
} from "../lib/financial-withholding-form"
import { nextCommandAttempt, type CommandAttempt } from "../lib/command-key"
import type { FinancialEntry } from "../types/financial-entry.types"
import type {
    FinancialWithholding,
    WithholdingTreatment,
} from "../types/financial-withholding.types"

interface Props {
    companyId: string
    entry: FinancialEntry
    canManage: boolean
    onClose: () => void
}

function listError(error: unknown) {
    if (apiErrorStatus(error) === 403) {
        return "Você não tem acesso às retenções deste lançamento."
    }
    if (apiErrorStatus(error) === 404) {
        return apiErrorCode(error) === "WITHHOLDING_NOT_FOUND"
            ? "O lançamento não existe mais."
            : "Retenções não estão disponíveis neste ambiente."
    }
    if (apiErrorStatus(error) === 503) {
        return "Retenções estão temporariamente indisponíveis."
    }
    return "Não foi possível carregar as retenções."
}

function commandError(error: unknown) {
    switch (apiErrorCode(error)) {
        case "STALE_ENTRY_VERSION":
            return "O lançamento mudou. Feche a janela, recarregue a lista e tente novamente."
        case "STALE_VERSION":
            return "Esta retenção foi alterada por outra pessoa. Atualize a lista."
        case "IDEMPOTENCY_MISMATCH":
            return "Esta operação já foi enviada com outros dados. Atualize a lista."
        case "FINANCIAL_PERIOD_CLOSED":
            return "A competência do lançamento está fechada."
        case "WITHHOLDING_NOT_FOUND":
            return "A retenção ou o lançamento não existe mais."
        case "WITHHOLDING_CONFLICT":
            return "Dados vinculados mudaram. Atualize a lista antes de tentar novamente."
    }
    if (apiErrorStatus(error) === 403) return "Você não tem permissão para alterar retenções."
    if (apiErrorStatus(error) === 404) return "Retenções não estão disponíveis ou o recurso não existe mais."
    if (apiErrorStatus(error) === 400) return "Confira os campos da retenção."
    if (apiErrorStatus(error) === 503) return "Retenções estão temporariamente indisponíveis."
    return "Não foi possível salvar a retenção."
}

function treatmentLabel(value: WithholdingTreatment) {
    return value === "PAYABLE" ? "A recolher" : "A compensar"
}

// O histórico vem da auditoria, que grava as ações com o prefixo FINANCIAL_WITHHOLDING_.
const withholdingActionLabel: Record<string, string> = {
    FINANCIAL_WITHHOLDING_CREATED: "Incluída",
    FINANCIAL_WITHHOLDING_UPDATED: "Alterada",
    FINANCIAL_WITHHOLDING_DELETED: "Excluída",
}

export function FinancialEntryWithholdingsModal({
    companyId,
    entry,
    canManage,
    onClose,
}: Props) {
    const queryClient = useQueryClient()
    const [page, setPage] = useState(0)
    const [treatment, setTreatment] = useState<WithholdingTreatment | "">("")
    const [editing, setEditing] = useState<FinancialWithholding | "new" | null>(null)
    const [form, setForm] = useState<FinancialWithholdingForm>(emptyFinancialWithholdingForm)
    const [formErrors, setFormErrors] = useState<Record<string, string>>({})
    const [message, setMessage] = useState("")
    const [error, setError] = useState("")
    const [deleteTarget, setDeleteTarget] = useState<FinancialWithholding | null>(null)
    const [historyTarget, setHistoryTarget] = useState<FinancialWithholding | null>(null)
    const [historyPage, setHistoryPage] = useState(0)
    const saveAttempt = useRef<CommandAttempt | null>(null)
    const deleteAttempt = useRef<CommandAttempt | null>(null)

    const list = useQuery({
        queryKey: ["financial-withholdings", companyId, entry.id, treatment, page] as const,
        queryFn: () => listFinancialWithholdings(companyId, entry.id, page, treatment),
        retry: false,
        placeholderData: (previous) => previous,
    })

    const history = useQuery({
        queryKey: [
            "financial-withholding-history",
            companyId,
            entry.id,
            historyTarget?.id ?? "",
            historyPage,
        ] as const,
        queryFn: () =>
            listFinancialWithholdingHistory(
                companyId,
                entry.id,
                historyTarget!.id,
                historyPage,
            ),
        enabled: Boolean(historyTarget),
        retry: false,
    })

    const save = useMutation({
        mutationFn: async () => {
            const errors = validateWithholdingForm(form)
            if (Object.keys(errors).length > 0) {
                setFormErrors(errors)
                throw new Error("FORM_INVALID")
            }

            const values = toWithholdingValues(form)
            const fingerprint = JSON.stringify({
                action: editing === "new" ? "create" : "update",
                entryId: entry.id,
                entryVersion: entry.version,
                withholdingId: editing === "new" ? null : editing?.id,
                expectedVersion: editing === "new" ? null : editing?.version,
                values,
            })
            const attempt = nextCommandAttempt(saveAttempt.current, fingerprint)
            saveAttempt.current = attempt

            return editing === "new"
                ? createFinancialWithholding(
                    companyId,
                    entry.id,
                    entry.version,
                    values,
                    attempt.key,
                )
                : updateFinancialWithholding(
                    companyId,
                    entry.id,
                    entry.version,
                    editing!.id,
                    editing!.version,
                    values,
                    attempt.key,
                )
        },
        retry: false,
        onSuccess: async () => {
            saveAttempt.current = null
            setEditing(null)
            setForm(emptyFinancialWithholdingForm)
            setFormErrors({})
            setError("")
            setMessage("Retenção salva.")
            await Promise.all([
                queryClient.invalidateQueries({
                    queryKey: ["financial-withholdings", companyId, entry.id],
                }),
                queryClient.invalidateQueries({
                    queryKey: ["financial-withholding-history", companyId, entry.id],
                }),
            ])
        },
        onError: (caught) => {
            if (!(caught instanceof Error && caught.message === "FORM_INVALID")) {
                setError(commandError(caught))
            }
        },
    })

    const remove = useMutation({
        mutationFn: (target: FinancialWithholding) => {
            const fingerprint = JSON.stringify({
                action: "delete",
                entryId: entry.id,
                entryVersion: entry.version,
                withholdingId: target.id,
                expectedVersion: target.version,
            })
            const attempt = nextCommandAttempt(deleteAttempt.current, fingerprint)
            deleteAttempt.current = attempt
            return deleteFinancialWithholding(
                companyId,
                entry.id,
                entry.version,
                target.id,
                target.version,
                attempt.key,
            )
        },
        retry: false,
        onSuccess: async () => {
            deleteAttempt.current = null
            setDeleteTarget(null)
            setHistoryTarget(null)
            setPage(0)
            setError("")
            setMessage("Retenção excluída.")
            await queryClient.invalidateQueries({
                queryKey: ["financial-withholdings", companyId, entry.id],
            })
        },
        onError: (caught) => setError(commandError(caught)),
    })

    function startCreate() {
        if (save.isPending) return
        setEditing("new")
        setForm(emptyFinancialWithholdingForm)
        setFormErrors({})
        setError("")
        setMessage("")
    }

    function startEdit(target: FinancialWithholding) {
        if (save.isPending) return
        setEditing(target)
        setForm(withholdingFormFrom(target))
        setFormErrors({})
        setError("")
        setMessage("")
    }

    const data = list.data

    return (
        <>
            <Modal width={980} labelledBy="withholdingsTitle" onClose={save.isPending || remove.isPending ? undefined : onClose}>
                <div className="mh">
                    <h2 id="withholdingsTitle">Retenções — {entry.values.description}</h2>
                    <button
                        type="button"
                        className="x"
                        aria-label="Fechar retenções"
                        disabled={save.isPending || remove.isPending}
                        onClick={onClose}
                    >
                        ×
                    </button>
                </div>
                <p className="help">
                    Valores informados. O FINEMP não calcula alíquota, base, vencimento fiscal
                    nem altera o valor do lançamento nesta tela.
                </p>

                <div className="filters">
                    <div className="f">
                        <label htmlFor="withholdingTreatment">Tratamento</label>
                        <select
                            id="withholdingTreatment"
                            value={treatment}
                            onChange={(event) => {
                                setTreatment(event.target.value as WithholdingTreatment | "")
                                setPage(0)
                            }}
                        >
                            <option value="">Todos</option>
                            <option value="PAYABLE">A recolher</option>
                            <option value="RECOVERABLE">A compensar</option>
                        </select>
                    </div>
                    {canManage ? (
                        <div className="f">
                            <label>&nbsp;</label>
                            <button
                                type="button"
                                className="btn"
                                disabled={save.isPending || remove.isPending}
                                onClick={startCreate}
                            >
                                + Retenção
                            </button>
                        </div>
                    ) : null}
                </div>

                {message ? <div className="alert i">{message}</div> : null}
                {error ? <div className="alert e">{error}</div> : null}

                {deleteTarget ? (
                    <section className="mbox" style={{ marginBottom: 16 }}>
                        <h3>Excluir retenção</h3>
                        <p>
                            A retenção "{deleteTarget.values.taxCode}" será removida.
                            O lançamento financeiro não será excluído.
                        </p>
                        <div className="mact">
                            <button
                                type="button"
                                className="btn sec"
                                disabled={remove.isPending}
                                onClick={() => setDeleteTarget(null)}
                                autoFocus
                            >
                                Cancelar
                            </button>
                            <button
                                type="button"
                                className="btn danger"
                                disabled={remove.isPending}
                                onClick={() => remove.mutate(deleteTarget)}
                            >
                                {remove.isPending ? "Excluindo…" : "Excluir"}
                            </button>
                        </div>
                    </section>
                ) : null}

                {list.isError ? (
                    <div className="alert e">{listError(list.error)}</div>
                ) : (
                    <>
                        <div className="tblwrap" style={list.isPlaceholderData ? { opacity: 0.6 } : undefined}>
                            <table>
                                <thead>
                                    <tr>
                                        <th>Código do tributo</th>
                                        <th>Tratamento</th>
                                        <th className="n">Valor</th>
                                        <th>Referência documental</th>
                                        <th>Ações</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {(data?.items ?? []).map((item) => (
                                        <tr key={item.id}>
                                            <td>{item.values.taxCode}</td>
                                            <td>{treatmentLabel(item.values.treatment)}</td>
                                            <td className="n">{formatExactCurrency(item.values.amount)}</td>
                                            <td>{item.values.documentReference || "—"}</td>
                                            <td>
                                                <div className="row-actions">
                                                    <button
                                                        type="button"
                                                        className="btn sec sm"
                                                        onClick={() => {
                                                            setHistoryTarget(item)
                                                            setHistoryPage(0)
                                                        }}
                                                    >
                                                        Histórico
                                                    </button>
                                                    {canManage ? (
                                                        <>
                                                            <button
                                                                type="button"
                                                                className="btn sec sm"
                                                                disabled={save.isPending || remove.isPending}
                                                                onClick={() => startEdit(item)}
                                                            >
                                                                Editar
                                                            </button>
                                                            <button
                                                                type="button"
                                                                className="btn sec sm"
                                                                disabled={save.isPending || remove.isPending}
                                                                onClick={() => setDeleteTarget(item)}
                                                            >
                                                                Excluir
                                                            </button>
                                                        </>
                                                    ) : null}
                                                </div>
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>

                        {list.isPending ? (
                            <div className="empty">Carregando…</div>
                        ) : data?.items.length === 0 ? (
                            <div className="empty">Nenhuma retenção informada.</div>
                        ) : null}

                        <Pager
                            page={page}
                            totalPages={data?.totalPages ?? 0}
                            disabled={list.isFetching}
                            onChange={setPage}
                        />
                    </>
                )}

                {editing ? (
                    <section className="mbox" style={{ marginTop: 16 }}>
                        <h3>{editing === "new" ? "Nova retenção" : "Editar retenção"}</h3>
                        <div className="fg">
                            <div className="fl">
                                <label htmlFor="withholdingTaxCode">Código do tributo</label>
                                <input
                                    id="withholdingTaxCode"
                                    maxLength={40}
                                    disabled={save.isPending}
                                    value={form.taxCode}
                                    onChange={(event) => setForm((current) => ({ ...current, taxCode: event.target.value }))}
                                />
                                {formErrors.taxCode ? <small className="err">{formErrors.taxCode}</small> : null}
                            </div>
                            <div className="fl">
                                <label htmlFor="withholdingTreatmentEdit">Tratamento</label>
                                <select
                                    id="withholdingTreatmentEdit"
                                    disabled={save.isPending}
                                    value={form.treatment}
                                    onChange={(event) =>
                                        setForm((current) => ({
                                            ...current,
                                            treatment: event.target.value as WithholdingTreatment,
                                        }))
                                    }
                                >
                                    <option value="PAYABLE">A recolher</option>
                                    <option value="RECOVERABLE">A compensar</option>
                                </select>
                            </div>
                            <div className="fl">
                                <label htmlFor="withholdingAmount">Valor</label>
                                <input
                                    id="withholdingAmount"
                                    inputMode="decimal"
                                    placeholder="0,00"
                                    disabled={save.isPending}
                                    value={form.amount}
                                    onChange={(event) => setForm((current) => ({ ...current, amount: event.target.value }))}
                                />
                                {formErrors.amount ? <small className="err">{formErrors.amount}</small> : null}
                            </div>
                            <div className="fl">
                                <label htmlFor="withholdingDocument">Referência documental</label>
                                <input
                                    id="withholdingDocument"
                                    maxLength={255}
                                    disabled={save.isPending}
                                    value={form.documentReference}
                                    onChange={(event) =>
                                        setForm((current) => ({ ...current, documentReference: event.target.value }))
                                    }
                                />
                                {formErrors.documentReference ? (
                                    <small className="err">{formErrors.documentReference}</small>
                                ) : null}
                            </div>
                        </div>
                        <div className="ma">
                            <button
                                type="button"
                                className="btn sec"
                                disabled={save.isPending}
                                onClick={() => setEditing(null)}
                            >
                                Cancelar
                            </button>
                            <button
                                type="button"
                                className="btn"
                                disabled={save.isPending}
                                onClick={() => save.mutate()}
                            >
                                {save.isPending ? "Salvando…" : "Salvar retenção"}
                            </button>
                        </div>
                    </section>
                ) : null}

                {historyTarget ? (
                    <section className="mbox" style={{ marginTop: 16 }}>
                        <div className="ph">
                            <div>
                                <h3>Histórico — {historyTarget.values.taxCode}</h3>
                                <p className="help">Auditoria oficial do recurso; nenhum cálculo é reconstruído aqui.</p>
                            </div>
                            <button type="button" className="btn sec" onClick={() => setHistoryTarget(null)}>
                                Fechar histórico
                            </button>
                        </div>
                        {history.isError ? (
                            <div className="alert e">Não foi possível carregar o histórico.</div>
                        ) : (
                            <>
                                <div className="tblwrap">
                                    <table>
                                        <thead>
                                            <tr>
                                                <th>Ação</th>
                                                <th>Quando</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            {(history.data?.items ?? []).map((event) => (
                                                <tr key={event.id}>
                                                    <td>{withholdingActionLabel[event.action] ?? "Alteração"}</td>
                                                    <td>{new Date(event.occurredAt).toLocaleString("pt-BR")}</td>
                                                </tr>
                                            ))}
                                        </tbody>
                                    </table>
                                </div>
                                {history.isPending ? <div className="empty">Carregando…</div> : null}
                                <Pager
                                    page={historyPage}
                                    totalPages={history.data?.totalPages ?? 0}
                                    disabled={history.isFetching}
                                    onChange={setHistoryPage}
                                />
                            </>
                        )}
                    </section>
                ) : null}
            </Modal>
        </>
    )
}
