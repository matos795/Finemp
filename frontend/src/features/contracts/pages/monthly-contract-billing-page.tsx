import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { ConfirmDialog } from "../../../components/finemp/confirm-dialog"
import { BillingOccurrenceFinancialEntryDialog } from "../components/billing-occurrence-financial-entry-dialog"
import { Pager } from "../../../components/finemp/pager"
import { Panel } from "../../../components/finemp/panel"
import { QueryError } from "../../../components/finemp/query-error"
import { useToast } from "../../../components/finemp/toast-context"
import {
    formatExactCurrency,
    formatIsoDate,
} from "../../../lib/formatters/decimal"
import { todayIso } from "../../../lib/formatters/local-date"
import { useCompanyPage } from "../../../lib/api/use-company-page"
import { useCompanyAccess } from "../../companies/company-access-context"
import {
    generateBillingOccurrences,
    getBillingOccurrences,
} from "../api/contracts-api"
import {
    billingPeriodLabel,
    billingStatusLabel,
    formatCompetence,
    generationConfirmation,
    generationResultMessage,
} from "../lib/billing"
import type { BillingOccurrenceLine } from "../types/contract.types"

const COMPETENCE = /^\d{4}-\d{2}$/

export function MonthlyContractBillingPage() {
    const { selectedCompany } = useCompanyAccess()
    return (
        <MonthlyContractBillingCompanyPage
            key={selectedCompany?.id ?? "no-company"}
        />
    )
}

function MonthlyContractBillingCompanyPage() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const canGenerate = Boolean(companyId) && hasPermission("CONTRACT_MANAGE")
    const canCreateFinancialEntry =
        Boolean(companyId) &&
        hasPermission("CONTRACT_MANAGE") &&
        hasPermission("FINANCIAL_ENTRY_MANAGE")
    const queryClient = useQueryClient()
    const showToast = useToast()
    const [competence, setCompetence] = useState(todayIso().slice(0, 7))
    const [page, setPage] = useCompanyPage(companyId, competence)
    const [confirming, setConfirming] = useState(false)
    const [financialEntrySelection, setFinancialEntrySelection] =
        useState<{ line: BillingOccurrenceLine; competence: string } | null>(null)

    const report = useQuery({
        queryKey: ["billing-occurrences", companyId, competence, page] as const,
        queryFn: ({ signal }) =>
            getBillingOccurrences(companyId!, competence, page, signal),
        enabled: Boolean(companyId && COMPETENCE.test(competence)),
        placeholderData: (previous) => previous,
        retry: false,
    })

    const data = report.isError ? undefined : report.data
    const items = data?.contracts.items ?? []
    // A geração só usa o resultado já carregado da competência escolhida.
    const current =
        data && !report.isPlaceholderData && data.competence === competence ? data : undefined

    const generate = useMutation({
        mutationFn: (target: string) => generateBillingOccurrences(companyId!, target),
        onSuccess: async (result) => {
            setConfirming(false)
            await queryClient.invalidateQueries({ queryKey: ["billing-occurrences", companyId] })
            showToast(generationResultMessage(result.created, result.targetCompetence))
        },
        onError: (caught) => {
            setConfirming(false)
            const status =
                typeof caught === "object" && caught !== null && "status" in caught
                    ? Number((caught as { status: unknown }).status)
                    : null
            showToast(
                status === 403
                    ? "Seu acesso não permite gerar cobranças."
                    : "Não foi possível gerar as cobranças. Tente novamente.",
                true,
            )
        },
    })

    useEffect(() => {
        const totalPages = data?.contracts.totalPages
        if (totalPages !== undefined && page > 0 && page >= totalPages) {
            setPage(Math.max(0, totalPages - 1))
        }
    }, [data?.contracts.totalPages, page, setPage])

    return (
        <>
            <Panel
                title="Faturamento do mês"
                help="Cada contrato ativo gera uma ocorrência de cobrança por competência do seu ciclo (mensal, bimestral, trimestral, semestral ou anual), contado a partir da competência de início. Gerar de novo não duplica."
            >
                <div className="filters">
                    <div className="f">
                        <label htmlFor="billingMonth">Competência</label>
                        <input
                            id="billingMonth"
                            type="month"
                            value={competence}
                            onChange={(event) => {
                                setCompetence(event.target.value)
                                setPage(0)
                            }}
                        />
                    </div>

                    {canGenerate ? (
                        <div className="f">
                            <label>&nbsp;</label>
                            <button
                                type="button"
                                className="btn"
                                disabled={!current || current.pendingThroughCompetence === 0 || generate.isPending}
                                title={
                                    current && current.pendingThroughCompetence === 0
                                        ? "Nada a gerar até esta competência."
                                        : undefined
                                }
                                onClick={() => setConfirming(true)}
                            >
                                Gerar cobranças até {formatCompetence(competence)}
                            </button>
                        </div>
                    ) : null}
                </div>

                {current && current.pendingBeforeCompetence > 0 ? (
                    <div className="alert w">
                        Há {current.pendingBeforeCompetence} cobrança(s) de competências anteriores ainda não
                        gerada(s). A geração até {formatCompetence(current.competence)} inclui essas pendências.
                    </div>
                ) : null}

                <p className="help">
                    Dia de vencimento 29, 30 ou 31 vira o último dia do mês quando ele não existe. Notas
                    fiscais, retenções, reajustes automáticos e 13º ainda não entram nesta tela.
                </p>
            </Panel>

            {report.isError ? (
                <QueryError
                    error={report.error}
                    messages={{
                        400: "Confira a competência informada.",
                        403: "Você não tem acesso aos contratos desta empresa.",
                    }}
                    fallback="Não foi possível carregar o faturamento do mês."
                    onRetry={() => report.refetch()}
                />
            ) : null}

            {data ? (
                <div style={report.isPlaceholderData ? { opacity: 0.6 } : undefined}>
                    <div className="cards">
                        <div className="card">
                            <div className="lb">Receitas geradas</div>
                            <div className="vl pos">{formatExactCurrency(data.generatedIncome)}</div>
                        </div>
                        <div className="card">
                            <div className="lb">Receitas a gerar</div>
                            <div className="vl">{formatExactCurrency(data.pendingIncome)}</div>
                        </div>
                        <div className="card">
                            <div className="lb">Despesas geradas</div>
                            <div className="vl neg">{formatExactCurrency(data.generatedExpense)}</div>
                        </div>
                        <div className="card">
                            <div className="lb">Despesas a gerar</div>
                            <div className="vl">{formatExactCurrency(data.pendingExpense)}</div>
                        </div>
                    </div>

                    <Panel
                        title={`Cobranças de ${formatCompetence(data.competence)}`}
                        help="Linhas “Gerada” mostram valor e vencimento congelados na geração. Linhas “A gerar” mostram o valor atual do contrato."
                    >
                        <div className="tblwrap">
                            <table>
                                <thead>
                                    <tr>
                                        <th>Parceiro</th>
                                        <th>Contrato</th>
                                        <th>Tipo</th>
                                        <th>Periodicidade</th>
                                        <th>Vencimento</th>
                                        <th className="n">Valor</th>
                                        <th>Situação</th>
                                        <th>Financeiro</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {items.map((line) => (
                                        <tr key={`${line.contractId}-${line.occurrenceId ?? "pending"}`}>
                                            <td>{line.businessPartnerName}</td>
                                            <td>{line.description}</td>
                                            <td>
                                                <span className={`badge ${line.direction === "INCOME" ? "b-ok" : "b-bad"}`}>
                                                    {line.direction === "INCOME" ? "Receita" : "Despesa"}
                                                </span>
                                            </td>
                                            <td>{billingPeriodLabel[line.billingPeriodMonths]}</td>
                                            <td>{formatIsoDate(line.dueDate)}</td>
                                            <td className="n">{formatExactCurrency(line.amount)}</td>
                                            <td>
                                                <span className={`badge ${line.status === "GENERATED" ? "b-ok" : "b-gold"}`}>
                                                    {billingStatusLabel[line.status]}
                                                </span>
                                            </td>
                                            <td>
                                                {line.status !== "GENERATED" ? (
                                                    <span className="mut">—</span>
                                                ) : line.financialEntryLinked ? (
                                                    <span className="badge b-ok">Lançamento criado</span>
                                                ) : canCreateFinancialEntry && current && line.occurrenceId ? (
                                                    <button
                                                        type="button"
                                                        className="btn sec sm"
                                                        onClick={() =>
                                                            setFinancialEntrySelection({
                                                                line,
                                                                competence: current.competence,
                                                            })
                                                        }
                                                    >
                                                        Criar lançamento
                                                    </button>
                                                ) : (
                                                    <span className="badge b-gold">Não criado</span>
                                                )}
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>

                        {items.length === 0 ? (
                            <div className="empty">
                                Nenhuma cobrança em {formatCompetence(data.competence)}: não há contrato ativo
                                cujo ciclo caia nesta competência.
                            </div>
                        ) : null}

                        <Pager
                            page={page}
                            totalPages={data.contracts.totalPages}
                            disabled={report.isFetching}
                            onChange={setPage}
                        />
                    </Panel>
                </div>
            ) : report.isPending && report.fetchStatus !== "idle" ? (
                <div className="empty">Carregando…</div>
            ) : null}

            {confirming && current ? (
                <ConfirmDialog
                    title={`Gerar cobranças até ${formatCompetence(current.competence)}`}
                    message={generationConfirmation(current)}
                    confirmLabel="Gerar cobranças"
                    busy={generate.isPending}
                    onConfirm={() => generate.mutate(current.competence)}
                    onCancel={() => setConfirming(false)}
                />
            ) : null}

            {financialEntrySelection && companyId ? (
                <BillingOccurrenceFinancialEntryDialog
                    companyId={companyId}
                    competence={financialEntrySelection.competence}
                    line={financialEntrySelection.line}
                    onClose={() => setFinancialEntrySelection(null)}
                />
            ) : null}
        </>
    )
}
