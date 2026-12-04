import { useMemo, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Modal } from "../../../components/finemp/modal"
import { Panel } from "../../../components/finemp/panel"
import { QueryError } from "../../../components/finemp/query-error"
import { ApiError } from "../../../lib/api/api-client"
import { formatExactCurrency, formatIsoDate } from "../../../lib/formatters/decimal"
import { parseMoneyInput } from "../../../lib/formatters/money-input"
import { useCompanyAccess } from "../../companies/company-access-context"
import {
    createManagerialBalanceAdjustment,
    listManagerialBalanceAdjustments,
    setManagerialBalanceAdjustmentActive,
    updateManagerialBalanceAdjustment,
} from "../api/managerial-balance-adjustments-api"
import type {
    ManagerialBalanceAdjustment,
    ManagerialBalanceAdjustmentFilter,
    ManagerialBalanceAdjustmentGroup,
    ManagerialBalanceAdjustmentValues,
} from "../types/managerial-balance-adjustment.types"

const groupLabels: Record<ManagerialBalanceAdjustmentGroup, string> = {
    OUTROS_CREDITOS: "Outros créditos",
    BENS_DIREITOS: "Bens e direitos",
    OUTRAS_OBRIGACOES_CP: "Outras obrigações — curto prazo",
    OUTRAS_OBRIGACOES_LP: "Outras obrigações — longo prazo",
}

const groupOptions = Object.entries(groupLabels) as Array<
    [ManagerialBalanceAdjustmentGroup, string]
>

type DialogState = { adjustment?: ManagerialBalanceAdjustment } | null

export function ManagerialBalanceAdjustmentsPage() {
    const { selectedCompany } = useCompanyAccess()
    return (
        <CompanyManagerialBalanceAdjustments
            key={selectedCompany?.id ?? "no-company"}
        />
    )
}

function CompanyManagerialBalanceAdjustments() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const canManage =
        Boolean(companyId) && hasPermission("FINANCIAL_ENTRY_MANAGE")
    const queryClient = useQueryClient()

    const [filter, setFilter] = useState<ManagerialBalanceAdjustmentFilter>({
        group: "",
        status: "active",
    })
    const [dialog, setDialog] = useState<DialogState>(null)

    const active =
        filter.status === "active"
            ? true
            : filter.status === "inactive"
                ? false
                : undefined

    const adjustments = useQuery({
        queryKey: ["managerial-balance-adjustments", companyId, active] as const,
        queryFn: () => listManagerialBalanceAdjustments(companyId!, active),
        enabled: Boolean(companyId),
        retry: false,
    })

    const rows = useMemo(
        () =>
            (adjustments.data ?? []).filter(
                (item) => !filter.group || item.group === filter.group,
            ),
        [adjustments.data, filter.group],
    )

    const toggle = useMutation({
        mutationFn: (adjustment: ManagerialBalanceAdjustment) =>
            setManagerialBalanceAdjustmentActive(
                companyId!,
                adjustment,
                !adjustment.active,
            ),
        onSuccess: () =>
            queryClient.invalidateQueries({
                queryKey: ["managerial-balance-adjustments", companyId],
            }),
    })

    return (
        <>
            <Panel
                title="Complementos patrimoniais"
                help="Valores gerenciais usados para completar o Balanço quando o FINEMP ainda não possui outra fonte operacional. Não são lançamentos contábeis e possuem vigência própria."
            >
                <div className="filters" data-tutorial-id="balance-adjustments-filters">
                    <div className="f">
                        <label htmlFor="balanceAdjustmentGroup">Grupo</label>
                        <select
                            id="balanceAdjustmentGroup"
                            value={filter.group}
                            onChange={(event) =>
                                setFilter({
                                    ...filter,
                                    group: event.target.value as
                                        | ManagerialBalanceAdjustmentGroup
                                        | "",
                                })
                            }
                        >
                            <option value="">Todos</option>
                            {groupOptions.map(([value, label]) => (
                                <option key={value} value={value}>
                                    {label}
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="f">
                        <label htmlFor="balanceAdjustmentStatus">Situação</label>
                        <select
                            id="balanceAdjustmentStatus"
                            value={filter.status}
                            onChange={(event) =>
                                setFilter({
                                    ...filter,
                                    status: event.target.value as
                                        ManagerialBalanceAdjustmentFilter["status"],
                                })
                            }
                        >
                            <option value="">Todos</option>
                            <option value="active">Ativos</option>
                            <option value="inactive">Inativos</option>
                        </select>
                    </div>

                    {canManage ? (
                        <div className="f">
                            <label>&nbsp;</label>
                            <button
                                data-tutorial-id="balance-adjustments-new"
                                type="button"
                                className="btn"
                                onClick={() => setDialog({})}
                            >
                                + Complemento
                            </button>
                        </div>
                    ) : null}
                </div>

                <div className="sub" style={{ marginTop: 8 }}>
                    O valor deve ser positivo. O grupo define se ele pertence ao
                    Ativo ou ao Passivo; não use sinal negativo para inverter o
                    lado patrimonial.
                </div>
            </Panel>

            {adjustments.isError ? (
                <QueryError
                    error={adjustments.error}
                    messages={{
                        403: "Você não tem acesso aos complementos patrimoniais desta empresa.",
                    }}
                    fallback="Não foi possível carregar os complementos patrimoniais."
                    onRetry={() => adjustments.refetch()}
                />
            ) : adjustments.isPending ? (
                <div className="empty">Carregando complementos patrimoniais…</div>
            ) : (
                <div className="panel" style={{ padding: 0 }} data-tutorial-id="balance-adjustments-table">
                    <div className="tblwrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>Descrição</th>
                                    <th>Grupo</th>
                                    <th className="n">Valor</th>
                                    <th>Desde</th>
                                    <th>Até</th>
                                    <th>Situação</th>
                                    {canManage ? <th>Ações</th> : null}
                                </tr>
                            </thead>
                            <tbody>
                                {rows.map((item) => (
                                    <tr key={item.id}>
                                        <td>{item.description}</td>
                                        <td>{groupLabels[item.group]}</td>
                                        <td className="n">
                                            {formatExactCurrency(item.amount)}
                                        </td>
                                        <td>{formatIsoDate(item.validFrom)}</td>
                                        <td>
                                            {item.validUntil
                                                ? formatIsoDate(item.validUntil)
                                                : "Sem término"}
                                        </td>
                                        <td>{item.active ? "Ativo" : "Inativo"}</td>
                                        {canManage ? (
                                            <td>
                                                <button
                                                    type="button"
                                                    className="btn sm"
                                                    onClick={() =>
                                                        setDialog({
                                                            adjustment: item,
                                                        })
                                                    }
                                                >
                                                    Editar
                                                </button>{" "}
                                                <button
                                                    type="button"
                                                    className="btn sm"
                                                    disabled={toggle.isPending}
                                                    onClick={() => toggle.mutate(item)}
                                                >
                                                    {item.active
                                                        ? "Desativar"
                                                        : "Reativar"}
                                                </button>
                                            </td>
                                        ) : null}
                                    </tr>
                                ))}
                                {!rows.length ? (
                                    <tr>
                                        <td
                                            colSpan={canManage ? 7 : 6}
                                            className="empty"
                                        >
                                            Nenhum complemento patrimonial neste filtro.
                                        </td>
                                    </tr>
                                ) : null}
                            </tbody>
                        </table>
                    </div>
                </div>
            )}

            {toggle.isError ? (
                <div className="alert e" style={{ marginTop: 12 }}>
                    {toggle.error instanceof ApiError &&
                    toggle.error.status === 409
                        ? "Este complemento foi alterado por outra pessoa. Recarregue a lista antes de tentar novamente."
                        : "Não foi possível alterar a situação do complemento."}
                </div>
            ) : null}

            {dialog && companyId ? (
                <AdjustmentDialog
                    companyId={companyId}
                    state={dialog}
                    onClose={() => setDialog(null)}
                    onSaved={() => {
                        setDialog(null)
                        void queryClient.invalidateQueries({
                            queryKey: [
                                "managerial-balance-adjustments",
                                companyId,
                            ],
                        })
                    }}
                />
            ) : null}
        </>
    )
}

function AdjustmentDialog({
    companyId,
    state,
    onClose,
    onSaved,
}: {
    companyId: string
    state: Exclude<DialogState, null>
    onClose: () => void
    onSaved: () => void
}) {
    const current = state.adjustment
    const [description, setDescription] = useState(current?.description ?? "")
    const [group, setGroup] = useState<ManagerialBalanceAdjustmentGroup>(
        current?.group ?? "OUTROS_CREDITOS",
    )
    const [amount, setAmount] = useState(current?.amount ?? "")
    const [validFrom, setValidFrom] = useState(current?.validFrom ?? "")
    const [validUntil, setValidUntil] = useState(current?.validUntil ?? "")

    const parsedAmount = parseMoneyInput(amount)
    const valid =
        description.trim().length >= 2 &&
        parsedAmount !== null &&
        !/^0+(?:\.0+)?$/.test(parsedAmount) &&
        Boolean(validFrom) &&
        (!validUntil || validUntil >= validFrom)

    const save = useMutation({
        mutationFn: async () => {
            if (!parsedAmount || !valid) {
                throw new Error("invalid")
            }

            const values: ManagerialBalanceAdjustmentValues = {
                description: description.trim(),
                group,
                amount: parsedAmount,
                validFrom,
                validUntil: validUntil || null,
            }

            return current
                ? updateManagerialBalanceAdjustment(companyId, current, values)
                : createManagerialBalanceAdjustment(companyId, values)
        },
        onSuccess: onSaved,
    })

    const error =
        save.error instanceof ApiError
            ? save.error.status === 409
                ? "Este complemento foi alterado por outra pessoa. O formulário foi mantido aberto; recarregue a lista antes de salvar novamente."
                : save.error.status === 400
                    ? "Confira valor, descrição e período de vigência."
                    : save.error.status === 403
                        ? "Você não tem permissão para alterar complementos patrimoniais."
                        : "Não foi possível salvar o complemento."
            : save.error
                ? "Confira os dados informados."
                : null

    return (
        <Modal
            width={620}
            labelledBy="balanceAdjustmentDialogTitle"
            onClose={save.isPending ? undefined : onClose}
        >
            <div className="mh">
                <h2 id="balanceAdjustmentDialogTitle">
                    {current ? "Editar complemento patrimonial" : "Novo complemento patrimonial"}
                </h2>
                <button
                    type="button"
                    className="btn sm"
                    onClick={onClose}
                    disabled={save.isPending}
                >
                    Fechar
                </button>
            </div>

            <form
                onSubmit={(event) => {
                    event.preventDefault()
                    if (valid && !save.isPending) save.mutate()
                }}
            >
                <div className="filters">
                    <div className="f" style={{ minWidth: 260 }}>
                        <label htmlFor="balanceAdjustmentDescription">Descrição</label>
                        <input
                            id="balanceAdjustmentDescription"
                            maxLength={160}
                            value={description}
                            onChange={(event) => setDescription(event.target.value)}
                            autoFocus
                        />
                    </div>

                    <div className="f">
                        <label htmlFor="balanceAdjustmentDialogGroup">Grupo</label>
                        <select
                            id="balanceAdjustmentDialogGroup"
                            value={group}
                            onChange={(event) =>
                                setGroup(
                                    event.target
                                        .value as ManagerialBalanceAdjustmentGroup,
                                )
                            }
                        >
                            {groupOptions.map(([value, label]) => (
                                <option key={value} value={value}>
                                    {label}
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="f">
                        <label htmlFor="balanceAdjustmentAmount">Valor</label>
                        <input
                            id="balanceAdjustmentAmount"
                            inputMode="decimal"
                            placeholder="0,00"
                            value={amount}
                            onChange={(event) => setAmount(event.target.value)}
                        />
                    </div>

                    <div className="f">
                        <label htmlFor="balanceAdjustmentValidFrom">Desde</label>
                        <input
                            id="balanceAdjustmentValidFrom"
                            type="date"
                            value={validFrom}
                            onChange={(event) => setValidFrom(event.target.value)}
                        />
                    </div>

                    <div className="f">
                        <label htmlFor="balanceAdjustmentValidUntil">
                            Até (opcional)
                        </label>
                        <input
                            id="balanceAdjustmentValidUntil"
                            type="date"
                            value={validUntil}
                            onChange={(event) => setValidUntil(event.target.value)}
                        />
                    </div>
                </div>

                {!valid && (amount || description || validFrom || validUntil) ? (
                    <div className="alert e">
                        Informe descrição, valor positivo e uma vigência válida.
                    </div>
                ) : null}

                {error ? <div className="alert e">{error}</div> : null}

                <div className="mactions">
                    <button
                        type="button"
                        className="btn"
                        onClick={onClose}
                        disabled={save.isPending}
                    >
                        Cancelar
                    </button>
                    <button
                        type="submit"
                        className="btn"
                        disabled={!valid || save.isPending}
                    >
                        {save.isPending ? "Salvando…" : "Salvar"}
                    </button>
                </div>
            </form>
        </Modal>
    )
}
