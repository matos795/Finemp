import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Modal } from "../../../components/finemp/modal"
import { parseMoneyInput } from "../../../lib/formatters/money-input"
import { Pager } from "../../../components/finemp/pager"
import { QueryError } from "../../../components/finemp/query-error"
import { useToast } from "../../../components/finemp/toast-context"
import { formatExactCurrency, formatIsoDate } from "../../../lib/formatters/decimal"
import { useCompanyPage } from "../../../lib/api/use-company-page"
import { ApiError } from "../../../lib/api/api-client"
import { useCompanyAccess } from "../../companies/company-access-context"
import {
    applyContractAdjustment,
    closeContract,
    createContract,
    deleteContract,
    listContractAdjustments,
    listContractPartnerOptions,
    listContracts,
    updateContract,
} from "../api/contracts-api"
import {
    defaultContractFilter,
    type Contract,
    type ContractDirection,
    type ContractFilter,
    type ContractValues,
} from "../types/contract.types"
import type { BillingPeriodMonths } from "../types/contract.types"
import { BILLING_PERIODS, billingPeriodLabel, dueMonthLabel } from "../lib/billing"
import {
    buildContractAdjustmentRequest,
    contractAdjustmentErrorMessage,
    economicIndexOptions,
} from "../lib/contract-adjustment"
import type { EconomicIndexType } from "../types/contract.types"

type DialogState = { contract?: Contract } | null
type AdjustmentDialogState = Contract | null

const directionLabel: Record<ContractDirection, string> = {
    INCOME: "Receita",
    EXPENSE: "Despesa",
}

function canManageContract(
    hasPermission: (permission: import("../../auth/types/auth.types").CompanyPermission) => boolean,
) {
    return hasPermission("CONTRACT_MANAGE")
}

function normalizeMoney(value: string) {
    return parseMoneyInput(value) ?? ""
}

function validMoney(value: string) {
    return parseMoneyInput(value) !== null
}

function todayLocalIso() {
    const now = new Date()
    const local = new Date(now.getTime() - now.getTimezoneOffset() * 60_000)
    return local.toISOString().slice(0, 10)
}


export function ContractsPage() {
    const { selectedCompany } = useCompanyAccess()
    return <ContractsCompanyPage key={selectedCompany?.id ?? "no-company"} />
}

function ContractsCompanyPage() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const canManage = Boolean(companyId) && canManageContract(hasPermission)
    const queryClient = useQueryClient()
    const showToast = useToast()

    const [filter, setFilter] = useState<ContractFilter>(defaultContractFilter)
    const [searchText, setSearchText] = useState("")
    const [dialog, setDialog] = useState<DialogState>(null)
    const [adjusting, setAdjusting] = useState<AdjustmentDialogState>(null)
    const [page, setPage] = useCompanyPage(companyId, JSON.stringify(filter))

    const contracts = useQuery({
        queryKey: ["contracts", companyId, filter, page] as const,
        queryFn: ({ signal }) => listContracts(companyId!, filter, page, signal),
        enabled: Boolean(companyId),
        placeholderData: (previous) => previous,
        retry: false,
    })

    useEffect(() => {
        if (searchText === filter.search) return
        const timer = window.setTimeout(
            () => setFilter((current) => ({ ...current, search: searchText })),
            350,
        )
        return () => window.clearTimeout(timer)
    }, [searchText, filter.search])

    useEffect(() => {
        const totalPages = contracts.data?.totalPages
        if (totalPages !== undefined && page > 0 && page >= totalPages) {
            setPage(Math.max(0, totalPages - 1))
        }
    }, [contracts.data?.totalPages, page, setPage])

    const closeMutation = useMutation({
        mutationFn: (contract: Contract) =>
            closeContract(companyId!, contract, todayLocalIso()),
        onSuccess: async () => {
            await queryClient.invalidateQueries({ queryKey: ["contracts", companyId] })
            showToast("Contrato encerrado. O histórico foi preservado.")
        },
        onError: async (error) => {
            if (error instanceof ApiError && error.status === 409) {
                await queryClient.invalidateQueries({ queryKey: ["contracts", companyId] })
                showToast("O contrato mudou. Atualize os dados e tente novamente.")
                return
            }
            showToast("Não foi possível encerrar o contrato.")
        },
    })

    const deleteMutation = useMutation({
        mutationFn: (contract: Contract) => deleteContract(companyId!, contract),
        onSuccess: async () => {
            await queryClient.invalidateQueries({ queryKey: ["contracts", companyId] })
            showToast("Contrato excluído.")
        },
        onError: async (error) => {
            if (error instanceof ApiError && error.code === "CONTRACT_HAS_HISTORY") {
                await queryClient.invalidateQueries({ queryKey: ["contracts", companyId] })
                showToast("Este contrato possui histórico. Use Encerrar para preservá-lo.")
                return
            }
            if (error instanceof ApiError && error.status === 409) {
                await queryClient.invalidateQueries({ queryKey: ["contracts", companyId] })
                showToast("O contrato mudou. Atualize os dados e tente novamente.")
                return
            }
            showToast("Não foi possível excluir o contrato.")
        },
    })

    const data = contracts.data
    const items = data?.items ?? []
    const commandBusy = closeMutation.isPending || deleteMutation.isPending

    return (
        <>
            <div className="filters">
                <div className="f">
                    <label htmlFor="contractStatus">Situação</label>
                    <select
                        id="contractStatus"
                        value={filter.active}
                        onChange={(event) =>
                            setFilter({
                                ...filter,
                                active: event.target.value as ContractFilter["active"],
                            })
                        }
                    >
                        <option value="true">Ativos</option>
                        <option value="false">Inativos</option>
                        <option value="">Todos</option>
                    </select>
                </div>

                <div className="f">
                    <label htmlFor="contractSearch">Buscar</label>
                    <input
                        id="contractSearch"
                        type="search"
                        maxLength={100}
                        placeholder="Contrato ou parceiro…"
                        value={searchText}
                        onChange={(event) => setSearchText(event.target.value)}
                    />
                </div>

                {canManage ? (
                    <div className="f">
                        <label>&nbsp;</label>
                        <button
                            type="button"
                            className="btn"
                            onClick={() => setDialog({})}
                        >
                            + Contrato
                        </button>
                    </div>
                ) : null}
            </div>

            {contracts.isError ? (
                <QueryError
                    error={contracts.error}
                    messages={{
                        400: "Confira os filtros.",
                        403: "Você não tem acesso aos contratos desta empresa.",
                        404: "Contratos não estão disponíveis neste ambiente.",
                    }}
                    fallback="Não foi possível carregar os contratos."
                    onRetry={() => contracts.refetch()}
                />
            ) : (
                <div className="panel" style={{ padding: 0 }}>
                    <div
                        className="tblwrap"
                        style={contracts.isPlaceholderData ? { opacity: 0.6 } : undefined}
                    >
                        <table>
                            <thead>
                                <tr>
                                    <th>Parceiro</th>
                                    <th>Contrato</th>
                                    <th>Tipo</th>
                                    <th>Vigência</th>
                                    <th>Periodicidade</th>
                                    <th>Vencimento</th>
                                    <th className="n">Valor da cobrança</th>
                                    <th>Situação</th>
                                    {canManage ? <th>Ações</th> : null}
                                </tr>
                            </thead>
                            <tbody>
                                {items.map((contract) => (
                                    <tr key={contract.id}>
                                        <td>{contract.businessPartnerName}</td>
                                        <td>{contract.description}</td>
                                        <td>
                                            <span className={`badge ${contract.direction === "INCOME" ? "b-ok" : "b-bad"}`}>
                                                {directionLabel[contract.direction]}
                                            </span>
                                        </td>
                                        <td>
                                            {formatIsoDate(contract.startDate)}
                                            {contract.endDate ? ` → ${formatIsoDate(contract.endDate)}` : ""}
                                        </td>
                                        <td>{billingPeriodLabel[contract.billingPeriodMonths]}</td>
                                        <td>
                                            Dia {contract.billingDay} · {dueMonthLabel(contract.dueNextMonth)}
                                        </td>
                                        <td className="n">{formatExactCurrency(contract.monthlyAmount)}</td>
                                        <td>
                                            <span className={`badge ${contract.active ? "b-ok" : "b-neu"}`}>
                                                {contract.active ? "Ativo" : "Inativo"}
                                            </span>
                                        </td>
                                        {canManage ? (
                                            <td>
                                                <button
                                                    type="button"
                                                    className="btn sec sm"
                                                    onClick={() => setDialog({ contract })}
                                                >
                                                    Editar
                                                </button>{" "}
                                                <button
                                                    type="button"
                                                    className="btn sec sm"
                                                    onClick={() => setAdjusting(contract)}
                                                >
                                                    Reajustar
                                                </button>{" "}
                                                {contract.active ? (
                                                    <button
                                                        type="button"
                                                        className="btn sec sm"
                                                        disabled={commandBusy}
                                                        onClick={() => {
                                                            if (window.confirm("Encerrar este contrato hoje? O histórico será preservado.")) {
                                                                closeMutation.mutate(contract)
                                                            }
                                                        }}
                                                    >
                                                        Encerrar
                                                    </button>
                                                ) : null}{" "}
                                                <button
                                                    type="button"
                                                    className="btn danger sm"
                                                    disabled={commandBusy}
                                                    onClick={() => {
                                                        if (window.confirm("Excluir este contrato? A exclusão só é permitida quando não existe histórico vinculado.")) {
                                                            deleteMutation.mutate(contract)
                                                        }
                                                    }}
                                                >
                                                    Excluir
                                                </button>
                                            </td>
                                        ) : null}
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>

                    {contracts.isPending ? (
                        <div className="empty">Carregando…</div>
                    ) : items.length === 0 ? (
                        <div className="empty">
                            Nenhum contrato encontrado.
                        </div>
                    ) : null}

                    <Pager
                        page={page}
                        totalPages={data?.totalPages ?? 0}
                        disabled={contracts.isFetching}
                        onChange={setPage}
                    />
                </div>
            )}

            {dialog && companyId ? (
                <ContractDialog
                    key={dialog.contract ? `${dialog.contract.id}-${dialog.contract.version}` : "new"}
                    companyId={companyId}
                    contract={dialog.contract}
                    onSaved={async () => {
                        await queryClient.invalidateQueries({
                            queryKey: ["contracts", companyId],
                        })
                        showToast(dialog.contract ? "Contrato atualizado." : "Contrato cadastrado.")
                        setDialog(null)
                    }}
                    onClose={() => setDialog(null)}
                />
            ) : null}

            {adjusting && companyId ? (
                <ContractAdjustmentDialog
                    key={`${adjusting.id}-${adjusting.version}`}
                    companyId={companyId}
                    contract={adjusting}
                    onApplied={async () => {
                        await queryClient.invalidateQueries({
                            queryKey: ["contracts", companyId],
                        })
                        showToast("Reajuste aplicado.")
                        setAdjusting(null)
                    }}
                    onClose={() => setAdjusting(null)}
                />
            ) : null}
        </>
    )
}

function ContractDialog({
    companyId,
    contract,
    onSaved,
    onClose,
}: {
    companyId: string
    contract?: Contract
    onSaved: () => Promise<void>
    onClose: () => void
}) {
    const queryClient = useQueryClient()
    const [partnerSearch, setPartnerSearch] = useState("")
    const [businessPartnerId, setBusinessPartnerId] =
        useState(contract?.businessPartnerId ?? "")
    const [selectedPartner, setSelectedPartner] = useState(
        contract
            ? { id: contract.businessPartnerId, name: contract.businessPartnerName }
            : null,
    )
    const [direction, setDirection] =
        useState<ContractDirection>(contract?.direction ?? "INCOME")
    const [description, setDescription] = useState(contract?.description ?? "")
    const [startDate, setStartDate] = useState(contract?.startDate ?? "")
    const [endDate, setEndDate] = useState(contract?.endDate ?? "")
    const [billingDay, setBillingDay] = useState(String(contract?.billingDay ?? 10))
    const [monthlyAmount, setMonthlyAmount] = useState(contract?.monthlyAmount ?? "")
    const [active, setActive] = useState(contract?.active ?? true)
    const [billingPeriodMonths, setBillingPeriodMonths] =
        useState<BillingPeriodMonths>(contract?.billingPeriodMonths ?? 1)
    const [dueNextMonth, setDueNextMonth] = useState(contract?.dueNextMonth ?? false)
    const [error, setError] = useState("")

    const partners = useQuery({
        queryKey: ["contract-partners", companyId, partnerSearch] as const,
        queryFn: ({ signal }) =>
            listContractPartnerOptions(companyId, partnerSearch, signal),
        retry: false,
    })

    const save = useMutation({
        mutationFn: async () => {
            setError("")

            const day = Number(billingDay)
            if (
                !businessPartnerId ||
                description.trim().length < 2 ||
                !startDate ||
                (endDate && endDate < startDate) ||
                !Number.isInteger(day) ||
                day < 1 ||
                day > 31 ||
                !validMoney(monthlyAmount)
            ) {
                throw new Error("VALIDATION")
            }

            const values: ContractValues = {
                businessPartnerId,
                direction,
                description: description.trim(),
                startDate,
                endDate: endDate || null,
                billingDay: day,
                monthlyAmount: normalizeMoney(monthlyAmount),
                active,
                billingPeriodMonths,
                dueNextMonth,
            }

            return contract
                ? updateContract(companyId, contract, values)
                : createContract(companyId, values)
        },
        onSuccess: () => onSaved(),
        onError: async (caught) => {
            const status =
                typeof caught === "object" &&
                caught !== null &&
                "status" in caught
                    ? Number((caught as { status: unknown }).status)
                    : null

            if (caught instanceof Error && caught.message === "VALIDATION") {
                setError("Confira parceiro, vigência, dia de vencimento e valor da cobrança.")
            } else if (
                caught instanceof ApiError &&
                caught.code === "CONTRACT_REFERENCED_PARTNER_CHANGE"
            ) {
                setError(
                    "Este contrato já tem cobrança gerada ou nota fiscal vinculada. O parceiro não pode ser trocado para não alterar esse histórico.",
                )
            } else if (
                caught instanceof ApiError &&
                caught.code === "CONTRACT_AMOUNT_LOCKED_BY_ADJUSTMENTS"
            ) {
                setError(
                    "Este contrato já tem reajuste registrado. Para mudar o valor, use Reajustar; os demais campos podem ser editados.",
                )
            } else if (status === 409) {
                await queryClient.invalidateQueries({
                    queryKey: ["contracts", companyId],
                })
                setError("O contrato foi alterado por outro usuário. A lista foi atualizada; feche e abra novamente.")
            } else if (status === 403) {
                setError("Seu acesso não permite alterar contratos.")
            } else {
                setError("Não foi possível salvar o contrato.")
            }
        },
    })

    const partnerItems = partners.data?.items ?? []
    const selectedPartnerMissing =
        selectedPartner &&
        !partnerItems.some((partner) => partner.id === selectedPartner.id)

    return (
        <Modal onClose={save.isPending ? undefined : onClose} labelledBy="contractDialogTitle">
                <h2 id="contractDialogTitle">
                    {contract ? "Editar contrato" : "Novo contrato"}
                </h2>

                <div className="fg">
                    <div className="fl full">
                        <label htmlFor="contractPartnerSearch">Buscar parceiro</label>
                        <input
                            id="contractPartnerSearch"
                            type="search"
                            value={partnerSearch}
                            onChange={(event) => setPartnerSearch(event.target.value)}
                            placeholder="Nome do cliente/fornecedor…"
                        />
                    </div>

                    <div className="fl full">
                        <label htmlFor="contractPartner">Parceiro</label>
                        <select
                            id="contractPartner"
                            value={businessPartnerId}
                            onChange={(event) => {
                                const id = event.target.value
                                setBusinessPartnerId(id)

                                if (!id) {
                                    setSelectedPartner(null)
                                    return
                                }

                                const partner = partnerItems.find(
                                    (candidate) => candidate.id === id,
                                )

                                if (partner) {
                                    setSelectedPartner(partner)
                                }
                            }}
                        >
                            <option value="">Selecione</option>
                            {selectedPartnerMissing ? (
                                <option value={selectedPartner.id}>
                                    {selectedPartner.name}
                                </option>
                            ) : null}
                            {partnerItems.map((partner) => (
                                <option value={partner.id} key={partner.id}>
                                    {partner.name}
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="fl">
                        <label htmlFor="contractDirection">Tipo</label>
                        <select
                            id="contractDirection"
                            value={direction}
                            onChange={(event) =>
                                setDirection(event.target.value as ContractDirection)
                            }
                        >
                            <option value="INCOME">Receita</option>
                            <option value="EXPENSE">Despesa</option>
                        </select>
                    </div>

                    <div className="fl">
                        <label htmlFor="contractAmount">Valor da cobrança</label>
                        <input
                            id="contractAmount"
                            type="text"
                            inputMode="decimal"
                            value={monthlyAmount}
                            onChange={(event) => setMonthlyAmount(event.target.value)}
                            placeholder="0,00"
                        />
                    </div>

                    <div className="fl full">
                        <label htmlFor="contractDescription">Descrição</label>
                        <input
                            id="contractDescription"
                            type="text"
                            maxLength={255}
                            value={description}
                            onChange={(event) => setDescription(event.target.value)}
                        />
                    </div>

                    <div className="fl">
                        <label htmlFor="contractStart">Início</label>
                        <input
                            id="contractStart"
                            type="date"
                            value={startDate}
                            onChange={(event) => setStartDate(event.target.value)}
                        />
                    </div>

                    <div className="fl">
                        <label htmlFor="contractEnd">Fim (opcional)</label>
                        <input
                            id="contractEnd"
                            type="date"
                            value={endDate}
                            onChange={(event) => setEndDate(event.target.value)}
                        />
                    </div>

                    <div className="fl">
                        <label htmlFor="contractBillingDay">Dia de vencimento</label>
                        <input
                            id="contractBillingDay"
                            type="number"
                            min="1"
                            max="31"
                            value={billingDay}
                            onChange={(event) => setBillingDay(event.target.value)}
                        />
                    </div>

                    <div className="fl">
                        <label htmlFor="contractPeriod">Periodicidade</label>
                        <select
                            id="contractPeriod"
                            value={billingPeriodMonths}
                            onChange={(event) =>
                                setBillingPeriodMonths(Number(event.target.value) as BillingPeriodMonths)
                            }
                        >
                            {BILLING_PERIODS.map((months) => (
                                <option value={months} key={months}>
                                    {billingPeriodLabel[months]}
                                </option>
                            ))}
                        </select>
                    </div>

                    <div className="fl">
                        <label htmlFor="contractDueMonth">Vencimento</label>
                        <select
                            id="contractDueMonth"
                            value={dueNextMonth ? "next" : "same"}
                            onChange={(event) => setDueNextMonth(event.target.value === "next")}
                        >
                            <option value="same">{dueMonthLabel(false)}</option>
                            <option value="next">{dueMonthLabel(true)}</option>
                        </select>
                    </div>

                    <div className="fl">
                        <label className="chk">
                            <input
                                type="checkbox"
                                checked={active}
                                onChange={(event) => setActive(event.target.checked)}
                            />
                            Contrato ativo
                        </label>
                    </div>
                </div>

                {partners.isError ? (
                    <div className="alert e">
                        Não foi possível consultar os parceiros desta empresa.
                    </div>
                ) : null}

                {error ? <div className="alert e">{error}</div> : null}

                <div className="mact">
                    <button
                        type="button"
                        className="btn sec"
                        disabled={save.isPending}
                        onClick={onClose}
                    >
                        Cancelar
                    </button>
                    <button
                        type="button"
                        className="btn"
                        disabled={save.isPending}
                        onClick={() => save.mutate()}
                    >
                        {save.isPending ? "Salvando…" : "Salvar"}
                    </button>
                </div>
            </Modal>
    )
}

function ContractAdjustmentDialog({
    companyId,
    contract,
    onApplied,
    onClose,
}: {
    companyId: string
    contract: Contract
    onApplied: () => Promise<void>
    onClose: () => void
}) {
    const [percent, setPercent] = useState("")
    const [indexType, setIndexType] = useState<EconomicIndexType | "">("")
    const [negativeConfirmed, setNegativeConfirmed] = useState(false)
    const [error, setError] = useState("")
    const queryClient = useQueryClient()

    const history = useQuery({
        queryKey: ["contract-adjustments", companyId, contract.id, contract.version] as const,
        queryFn: ({ signal }) => listContractAdjustments(companyId, contract.id, signal),
        retry: false,
    })

    const apply = useMutation({
        mutationFn: async () => {
            setError("")
            const request = buildContractAdjustmentRequest(
                percent,
                negativeConfirmed,
                indexType,
                contract.version,
            )
            if (!request) throw new Error("VALIDATION")
            return applyContractAdjustment(companyId, contract.id, request)
        },
        onSuccess: () => onApplied(),
        onError: async (caught) => {
            if (caught instanceof ApiError && caught.status === 409) {
                // Versão obsoleta: recarrega a lista para que reabrir use a versão atual.
                await queryClient.invalidateQueries({ queryKey: ["contracts", companyId] })
            }
            setError(
                caught instanceof Error && caught.message === "VALIDATION"
                    ? "Informe um percentual entre -100 e 100, com até 4 casas decimais."
                    : contractAdjustmentErrorMessage(caught),
            )
        },
    })

    const negative = percent.trim().startsWith("-")

    return (
        <Modal onClose={apply.isPending ? undefined : onClose} labelledBy="contractAdjustmentTitle">
            <h2 id="contractAdjustmentTitle">Reajustar contrato</h2>
            <p className="muted">
                {contract.description} · valor atual {formatExactCurrency(contract.monthlyAmount)}.
                A data do reajuste é 12 meses após o último reajuste (ou após o início do contrato).
                Cobranças já geradas não mudam.
            </p>

            <div className="fg">
                <div className="fl">
                    <label htmlFor="contractAdjustmentPercent">Percentual (%)</label>
                    <input
                        id="contractAdjustmentPercent"
                        value={percent}
                        inputMode="decimal"
                        placeholder="Ex.: 4,62"
                        onChange={(event) => setPercent(event.target.value)}
                    />
                </div>
                <div className="fl">
                    <label htmlFor="contractAdjustmentIndex">Índice</label>
                    <select
                        id="contractAdjustmentIndex"
                        value={indexType}
                        onChange={(event) =>
                            setIndexType(event.target.value as EconomicIndexType | "")
                        }
                    >
                        {economicIndexOptions.map((option) => (
                            <option key={option.value} value={option.value}>
                                {option.label}
                            </option>
                        ))}
                    </select>
                </div>
            </div>

            {negative ? (
                <label className="chk">
                    <input
                        type="checkbox"
                        checked={negativeConfirmed}
                        onChange={(event) => setNegativeConfirmed(event.target.checked)}
                    />
                    Confirmo o reajuste negativo (sem confirmação, o percentual é aplicado como 0%).
                </label>
            ) : null}

            <h3>Histórico de reajustes</h3>
            {history.isError ? (
                <QueryError
                    error={history.error}
                    fallback="Não foi possível carregar o histórico de reajustes."
                    onRetry={() => history.refetch()}
                />
            ) : (history.data ?? []).length === 0 ? (
                <div className="empty">
                    {history.isPending ? "Carregando…" : "Nenhum reajuste aplicado."}
                </div>
            ) : (
                <div className="tblwrap">
                    <table>
                        <thead>
                            <tr>
                                <th>Data</th>
                                <th>Índice</th>
                                <th className="n">%</th>
                                <th className="n">De</th>
                                <th className="n">Para</th>
                            </tr>
                        </thead>
                        <tbody>
                            {(history.data ?? []).map((item) => (
                                <tr key={item.id}>
                                    <td>{formatIsoDate(item.adjustmentDate)}</td>
                                    <td>
                                        {economicIndexOptions.find(
                                            (option) => option.value === (item.indexType ?? ""),
                                        )?.label ?? "—"}
                                    </td>
                                    <td className="n">{item.percent}</td>
                                    <td className="n">{formatExactCurrency(item.fromAmount)}</td>
                                    <td className="n">{formatExactCurrency(item.toAmount)}</td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            )}

            {error ? <div className="alert e">{error}</div> : null}

            <div className="mact">
                <button
                    type="button"
                    className="btn sec"
                    disabled={apply.isPending}
                    onClick={onClose}
                >
                    Cancelar
                </button>
                <button
                    type="button"
                    className="btn"
                    disabled={apply.isPending}
                    onClick={() => apply.mutate()}
                >
                    {apply.isPending ? "Aplicando…" : "Aplicar reajuste"}
                </button>
            </div>
        </Modal>
    )
}
