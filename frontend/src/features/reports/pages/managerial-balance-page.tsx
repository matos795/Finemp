import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Panel } from "../../../components/finemp/panel"
import { QueryError } from "../../../components/finemp/query-error"
import { ApiError } from "../../../lib/api/api-client"
import { formatExactCurrency, formatIsoDate } from "../../../lib/formatters/decimal"
import { todayIso } from "../../../lib/formatters/local-date"
import { useCompanyAccess } from "../../companies/company-access-context"
import {
    createManagerialBalanceAdjustment,
    deactivateManagerialBalanceAdjustment,
    listManagerialBalanceAdjustments,
    updateManagerialBalanceAdjustment,
} from "../api/managerial-balance-api"
import type {
    ManagerialBalanceAdjustment,
    ManagerialBalanceAdjustmentGroup,
} from "../types/managerial-balance.types"

const GROUPS: Array<{ value: ManagerialBalanceAdjustmentGroup; label: string }> = [
    { value: "OTHER_CURRENT_ASSETS", label: "Outros créditos" },
    { value: "OTHER_NON_CURRENT_ASSETS", label: "Bens e direitos" },
    { value: "OTHER_CURRENT_LIABILITIES", label: "Outras obrigações CP" },
    { value: "OTHER_NON_CURRENT_LIABILITIES", label: "Obrigações LP" },
]

const amountPattern = /^\d+(?:[.,]\d{1,2})?$/

interface Draft {
    id: string | null
    group: ManagerialBalanceAdjustmentGroup
    description: string
    amount: string
    validFrom: string
    validUntil: string
    version: number | null
}

function emptyDraft(): Draft {
    return {
        id: null,
        group: "OTHER_CURRENT_ASSETS",
        description: "",
        amount: "",
        validFrom: todayIso(),
        validUntil: "",
        version: null,
    }
}

export function ManagerialBalancePage() {
    const { selectedCompany } = useCompanyAccess()
    return (
        <CompanyManagerialBalancePage
            key={selectedCompany?.id ?? "no-company"}
        />
    )
}

function CompanyManagerialBalancePage() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const canManage = hasPermission("BALANCE_SHEET_MANAGE")
    const queryClient = useQueryClient()
    const [draft, setDraft] = useState<Draft>(emptyDraft())
    const [showInactive, setShowInactive] = useState(false)
    const [message, setMessage] = useState("")

    const adjustments = useQuery({
        queryKey: ["managerial-balance-adjustments", companyId] as const,
        queryFn: () => listManagerialBalanceAdjustments(companyId!),
        enabled: Boolean(companyId),
        retry: false,
    })

    const refresh = async () => {
        await queryClient.invalidateQueries({
            queryKey: ["managerial-balance-adjustments", companyId],
        })
    }

    const save = useMutation({
        mutationFn: async () => {
            if (!companyId) throw new Error("Empresa não selecionada.")
            const input = {
                group: draft.group,
                description: draft.description.trim(),
                amount: draft.amount.trim().replace(",", "."),
                validFrom: draft.validFrom,
                validUntil: draft.validUntil || null,
                expectedVersion: draft.id ? draft.version : null,
            }
            return draft.id
                ? updateManagerialBalanceAdjustment(companyId, draft.id, input)
                : createManagerialBalanceAdjustment(companyId, input)
        },
        onSuccess: async () => {
            setMessage(draft.id ? "Complemento atualizado." : "Complemento adicionado.")
            setDraft(emptyDraft())
            await refresh()
        },
    })

    const deactivate = useMutation({
        mutationFn: async (row: ManagerialBalanceAdjustment) => {
            if (!companyId) throw new Error("Empresa não selecionada.")
            return deactivateManagerialBalanceAdjustment(
                companyId,
                row.id,
                row.version,
            )
        },
        onSuccess: async () => {
            setMessage("Complemento desativado.")
            await refresh()
        },
    })

    const visible = (adjustments.data ?? []).filter(
        (row) => showInactive || row.active,
    )

    const validDraft =
        draft.description.trim().length >= 2
        && amountPattern.test(draft.amount.trim())
        && Boolean(draft.validFrom)
        && (!draft.validUntil || draft.validUntil >= draft.validFrom)

    const error = save.error ?? deactivate.error
    const errorMessage = error instanceof ApiError
        ? error.code === "MANAGERIAL_BALANCE_ADJUSTMENT_STALE_VERSION"
            ? "Este complemento foi alterado por outra pessoa. Recarregue antes de salvar."
            : error.status === 403
                ? "Você não tem permissão para alterar o Balanço desta empresa."
                : error.status === 400
                    ? "Confira grupo, descrição, valor e vigência."
                    : "Não foi possível concluir a operação."
        : error
            ? "Não foi possível concluir a operação."
            : null

    return (
        <>
            <Panel
                title="Balanço gerencial — complementos patrimoniais"
                help="Cadastre valores que não vêm automaticamente de Caixa, Contas a receber/pagar, Estoque ou Bens. O Balanço consolidado será calculado pelo backend quando todas as fontes oficiais estiverem integradas."
            >
                <div className="alert">
                    Esta tela mantém apenas os complementos manuais da referência FINEMP.
                    Ela ainda não representa, sozinha, o total do Ativo, Passivo ou Patrimônio Líquido.
                </div>

                {canManage ? (
                    <div className="filters" style={{ marginTop: 16 }}>
                        <div className="f">
                            <label htmlFor="balanceGroup">Grupo</label>
                            <select
                                id="balanceGroup"
                                value={draft.group}
                                onChange={(event) =>
                                    setDraft({
                                        ...draft,
                                        group: event.target.value as ManagerialBalanceAdjustmentGroup,
                                    })
                                }
                            >
                                {GROUPS.map((group) => (
                                    <option key={group.value} value={group.value}>
                                        {group.label}
                                    </option>
                                ))}
                            </select>
                        </div>
                        <div className="f">
                            <label htmlFor="balanceDescription">Descrição</label>
                            <input
                                id="balanceDescription"
                                maxLength={160}
                                value={draft.description}
                                onChange={(event) =>
                                    setDraft({ ...draft, description: event.target.value })
                                }
                                placeholder="Ex.: depósito judicial"
                            />
                        </div>
                        <div className="f">
                            <label htmlFor="balanceAmount">Valor</label>
                            <input
                                id="balanceAmount"
                                inputMode="decimal"
                                value={draft.amount}
                                onChange={(event) =>
                                    setDraft({ ...draft, amount: event.target.value })
                                }
                                placeholder="0,00"
                            />
                        </div>
                        <div className="f">
                            <label htmlFor="balanceFrom">Desde</label>
                            <input
                                id="balanceFrom"
                                type="date"
                                value={draft.validFrom}
                                onChange={(event) =>
                                    setDraft({ ...draft, validFrom: event.target.value })
                                }
                            />
                        </div>
                        <div className="f">
                            <label htmlFor="balanceUntil">Até (opcional)</label>
                            <input
                                id="balanceUntil"
                                type="date"
                                value={draft.validUntil}
                                onChange={(event) =>
                                    setDraft({ ...draft, validUntil: event.target.value })
                                }
                            />
                        </div>
                        <div className="f" style={{ justifyContent: "flex-end" }}>
                            <div className="mact">
                                {draft.id ? (
                                    <button
                                        type="button"
                                        className="btn sec"
                                        onClick={() => setDraft(emptyDraft())}
                                    >
                                        Cancelar
                                    </button>
                                ) : null}
                                <button
                                    type="button"
                                    className="btn primary"
                                    disabled={!validDraft || save.isPending}
                                    onClick={() => save.mutate()}
                                >
                                    {save.isPending
                                        ? "Salvando…"
                                        : draft.id
                                            ? "Salvar alterações"
                                            : "Adicionar complemento"}
                                </button>
                            </div>
                        </div>
                    </div>
                ) : (
                    <p className="help">
                        Você possui acesso de consulta. Alterações exigem a permissão de gestão do Balanço.
                    </p>
                )}

                {errorMessage ? <div className="alert e">{errorMessage}</div> : null}
                {message ? <div className="alert ok">{message}</div> : null}
            </Panel>

            <Panel
                title="Complementos cadastrados"
                help="A vigência é inclusiva: o item participa do futuro Balanço desde a data inicial até a data final informada."
            >
                <label>
                    <input
                        type="checkbox"
                        checked={showInactive}
                        onChange={(event) => setShowInactive(event.target.checked)}
                    />{" "}
                    Mostrar desativados
                </label>

                {adjustments.isError ? (
                    <QueryError
                        error={adjustments.error}
                        messages={{
                            403: "Você não tem acesso ao Balanço desta empresa.",
                        }}
                        fallback="Não foi possível carregar os complementos patrimoniais."
                        onRetry={() => adjustments.refetch()}
                    />
                ) : null}

                {adjustments.isPending ? (
                    <div className="empty">Carregando…</div>
                ) : visible.length === 0 ? (
                    <div className="empty">
                        Nenhum complemento patrimonial cadastrado.
                    </div>
                ) : (
                    <div className="tblwrap" style={{ marginTop: 12 }}>
                        <table>
                            <thead>
                                <tr>
                                    <th>Grupo</th>
                                    <th>Descrição</th>
                                    <th className="n">Valor</th>
                                    <th>Vigência</th>
                                    <th>Status</th>
                                    <th />
                                </tr>
                            </thead>
                            <tbody>
                                {visible.map((row) => (
                                    <tr key={row.id}>
                                        <td>{groupLabel(row.group)}</td>
                                        <td>{row.description}</td>
                                        <td className="n">{formatExactCurrency(row.amount)}</td>
                                        <td>
                                            {formatIsoDate(row.validFrom)}
                                            {" → "}
                                            {row.validUntil ? formatIsoDate(row.validUntil) : "sem término"}
                                        </td>
                                        <td>
                                            <span className={row.active ? "tag ok" : "tag pend"}>
                                                {row.active ? "Ativo" : "Desativado"}
                                            </span>
                                        </td>
                                        <td>
                                            {canManage && row.active ? (
                                                <div className="mact">
                                                    <button
                                                        type="button"
                                                        className="btn sq"
                                                        onClick={() =>
                                                            setDraft({
                                                                id: row.id,
                                                                group: row.group,
                                                                description: row.description,
                                                                amount: row.amount,
                                                                validFrom: row.validFrom,
                                                                validUntil: row.validUntil ?? "",
                                                                version: row.version,
                                                            })
                                                        }
                                                    >
                                                        Editar
                                                    </button>
                                                    <button
                                                        type="button"
                                                        className="btn sec sq"
                                                        disabled={deactivate.isPending}
                                                        onClick={() => deactivate.mutate(row)}
                                                    >
                                                        Desativar
                                                    </button>
                                                </div>
                                            ) : null}
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                )}
            </Panel>
        </>
    )
}

function groupLabel(group: ManagerialBalanceAdjustmentGroup) {
    return GROUPS.find((item) => item.value === group)?.label ?? group
}
