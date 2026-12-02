import {
    Fragment,
    useState,
    type ReactNode,
} from "react"
import { QueryError } from "../../../components/finemp/query-error"
import { formatExactCurrency } from "../../../lib/formatters/decimal"
import { todayIso } from "../../../lib/formatters/local-date"
import { useCompanyAccess } from "../../companies/company-access-context"
import { CashAmountCell } from "../components/cash-amount-cell"
import {
    MonthlyCashCategoryRows,
    type CategoryCellTarget,
} from "../components/monthly-cash-category-rows"
import { MonthlyCashTitlesDialog } from "../components/monthly-cash-titles-dialog"
import { useMonthlyCashFlowStatement } from "../hooks/use-cash-totals"
import { useResultCenterFilter } from "../hooks/use-result-center-filter"
import { useToast } from "../../../components/finemp/toast-context"
import { downloadCsv } from "../../../lib/export/download-csv"
import { monthLabels } from "../lib/calendar-labels"
import {
    canDrillCategories,
    cashFlowBalanceNote,
    cashFlowColumnLabel,
    cashFlowModeNote,
    cashFlowStatementCsv,
    cashFlowCsvFilename,
} from "../lib/monthly-cash-flow"
import type {
    CashFlowActivity,
    CashFlowActivityRows,
    CashFlowMode,
    CashFlowRow,
    CashFlowView,
} from "../types/cash-flow-statement.types"
import type {
    CashDirection,
    MonthlyCashDetailFilter,
} from "../types/cash-totals.types"

/** Rótulos do protótipo (NOMES do renderMensal). */
const activities: {
    activity: CashFlowActivity
    names: [string, string, string]
}[] = [
    {
        activity: "OPERATING",
        names: ["FLUXO OPERACIONAL", "Recebimentos operacionais", "(−) Pagamentos operacionais"],
    },
    {
        activity: "INVESTING",
        names: ["FLUXO DE INVESTIMENTO", "Entradas (venda de bens, resgates)", "(−) Investimentos (capex)"],
    },
    {
        activity: "FINANCING",
        names: ["FLUXO DE FINANCIAMENTO", "Entradas (empréstimos, aportes)", "(−) Saídas (parcelas, lucros, retiradas)"],
    },
]

const directions: CashDirection[] = ["INCOME", "EXPENSE"]

const errorMessages = {
    400: "Confira o ano e o período.",
    403: "Você não tem acesso ao fluxo de caixa desta empresa.",
    404: "O fluxo mensal não está disponível neste ambiente.",
}

type LinesBy = "CATEGORY" | "COST"

/** Células com os valores do servidor: colunas, total e média (— quando não se aplica). */
function ValueCells({ row }: { row: CashFlowRow | null | undefined }) {
    if (!row) return null

    return (
        <>
            {row.values.map((value, index) => (
                <CashAmountCell
                    key={index}
                    value={value}
                />
            ))}
            <CashAmountCell value={row.total} />
            {row.average === null ? <td className="n med">—</td> : <CashAmountCell value={row.average} />}
        </>
    )
}

function costRows(rows: CashFlowActivityRows, direction: CashDirection) {
    return direction === "INCOME"
        ? ([["Fixos", rows.incomeFixed], ["Variáveis", rows.incomeVariable]] as const)
        : ([["Fixos", rows.expenseFixed], ["Variáveis", rows.expenseVariable]] as const)
}

/**
 * Fluxo de caixa › Fluxo mensal. Entradas, saídas, líquidos por atividade,
 * fluxo livre, variação, saldos (F01), total e média vêm prontos do
 * demonstrativo do servidor (#664); categorias e títulos, das consultas
 * de detalhe. Nada é somado no navegador.
 */
export function MonthlyCashFlowPage() {
    const { selectedCompany } =
        useCompanyAccess()

    const companyId = selectedCompany?.id

    const today = todayIso()
    const currentYear = Number(today.slice(0, 4))
    const currentMonth = Number(today.slice(5, 7))

    const [year, setYear] = useState(currentYear)
    const [mode, setMode] = useState<CashFlowMode>("REALIZED")
    const [view, setView] = useState<CashFlowView>("MONTH")
    const [linesBy, setLinesBy] = useState<LinesBy>("CATEGORY")
    const [firstMonth, setFirstMonth] = useState(0)
    const [lastMonth, setLastMonth] = useState(11)
    const [open, setOpen] = useState<Record<string, boolean>>({})
    const { center, setCenter, centers } = useResultCenterFilter(companyId)
    const toast = useToast()
    const [titlesTarget, setTitlesTarget] = useState<{
        filter: MonthlyCashDetailFilter
        title: string
    } | null>(null)

    const statement = useMonthlyCashFlowStatement(companyId, {
        year,
        fromMonth: firstMonth + 1,
        toMonth: lastMonth + 1,
        mode,
        view,
        resultCenterId: center || undefined,
    })

    const data = statement.data
    const years = Array.from({ length: 6 }, (_, index) => currentYear + 1 - index)
    const columns = data?.columns ?? []
    // O detalhe por categoria usa o modo e a visão da tela, não os do dado anterior.
    const drill = canDrillCategories(view, mode)
    const expandable = linesBy === "COST" || drill

    function toggle(key: string) {
        setOpen((previous) => ({ ...previous, [key]: !previous[key] }))
    }

    function setAll(value: boolean) {
        const next: Record<string, boolean> = {}

        activities.forEach(({ activity }) =>
            directions.forEach((direction) => {
                next[`${activity}|${direction}`] = value
            }),
        )

        setOpen(next)
    }

    function activityRows(activity: CashFlowActivity) {
        return data?.activities.find((row) => row.activity === activity)
    }

    function openTitles(
        activity: CashFlowActivity,
        direction: CashDirection,
        target: CategoryCellTarget,
    ) {
        if (mode === "ALL") return

        const month = `${String(year).padStart(4, "0")}-${String(target.monthIndex + 1).padStart(2, "0")}`

        setTitlesTarget({
            filter: {
                month,
                direction,
                state: mode,
                activity,
                categoryId: target.categoryId,
                resultCenterId: center || undefined,
            },
            title: `${target.label} · ${monthLabels[target.monthIndex]}/${year}`,
        })
    }

    const balanceNote = data ? cashFlowBalanceNote(data) : ""

    const totalRow = (label: ReactNode, row: CashFlowRow | null | undefined, title?: string) => (
        <tr className="tot">
            <td title={title}>{label}</td>
            {row ? (
                <ValueCells row={row} />
            ) : (
                Array.from({ length: columns.length + 2 }, (_, index) => (
                    <td
                        key={index}
                        className="n"
                        title={title}
                    >
                        —
                    </td>
                ))
            )}
        </tr>
    )

    const cards: [string, string, CashFlowRow | undefined][] = [
        [`Caixa operacional ${year}`, "gerado pela operação", activityRows("OPERATING")?.net],
        ["Investimentos", "compra e venda de bens", activityRows("INVESTING")?.net],
        ["Fluxo de caixa livre", "operacional + investimento", data?.freeCashFlow],
        ["Financiamentos e sócios", "empréstimos, aportes, lucros", activityRows("FINANCING")?.net],
    ]

    return (
        <>
            <div className="filters">
                <div className="f">
                    <label htmlFor="fcCR">Centro de resultado</label>
                    <select
                        id="fcCR"
                        value={center}
                        disabled={centers.isPending || centers.isError}
                        title={centers.isError ? "Não foi possível carregar os centros de resultado." : "Inclui os subcentros"}
                        onChange={(event) => setCenter(event.target.value)}
                    >
                        <option value="">Todos</option>
                        {(centers.data ?? []).map((option) => (
                            <option
                                key={option.id}
                                value={option.id}
                            >
                                {option.code} {option.name}
                            </option>
                        ))}
                    </select>
                </div>

                <div className="f">
                    <label htmlFor="mAno">Ano</label>
                    <select
                        id="mAno"
                        value={year}
                        onChange={(event) => setYear(Number(event.target.value))}
                    >
                        {years.map((option) => (
                            <option
                                key={option}
                                value={option}
                            >
                                {option}
                            </option>
                        ))}
                    </select>
                </div>

                <div className="f">
                    <label>Valores</label>
                    <div className="tabs">
                        {([
                            ["ALL", "Realizado + em aberto"],
                            ["REALIZED", "Só realizado"],
                            ["OPEN", "Só em aberto"],
                        ] as const).map(([value, label]) => (
                            <button
                                key={value}
                                type="button"
                                className={mode === value ? "pill on" : "pill"}
                                onClick={() => setMode(value)}
                            >
                                {label}
                            </button>
                        ))}
                    </div>
                </div>

                <div className="f">
                    <label>Abrir as linhas por</label>
                    <div className="tabs">
                        <button
                            type="button"
                            className={linesBy === "CATEGORY" ? "pill on" : "pill"}
                            onClick={() => setLinesBy("CATEGORY")}
                        >
                            Grupo e categoria
                        </button>
                        <button
                            type="button"
                            className={linesBy === "COST" ? "pill on" : "pill"}
                            onClick={() => setLinesBy("COST")}
                        >
                            Fixo e variável
                        </button>
                    </div>
                </div>

                <div className="f">
                    <label>Visão</label>
                    <div className="tabs">
                        {([
                            ["MONTH", "Mensal"],
                            ["QUARTER", "Trimestral"],
                            ["YEAR", "Anual"],
                        ] as const).map(([value, label]) => (
                            <button
                                key={value}
                                type="button"
                                className={view === value ? "pill on" : "pill"}
                                onClick={() => setView(value)}
                            >
                                {label}
                            </button>
                        ))}
                    </div>
                </div>

                <div className="f">
                    <label htmlFor="perDe">Período</label>
                    <div style={{ display: "flex", gap: 6, alignItems: "center" }}>
                        <select
                            id="perDe"
                            value={firstMonth}
                            onChange={(event) => {
                                const value = Number(event.target.value)
                                setFirstMonth(value)
                                setLastMonth((previous) => Math.max(previous, value))
                            }}
                        >
                            {monthLabels.map((label, index) => (
                                <option
                                    key={label}
                                    value={index}
                                >
                                    {label}
                                </option>
                            ))}
                        </select>
                        <span className="mut">até</span>
                        <select
                            id="perAte"
                            value={lastMonth}
                            onChange={(event) => {
                                const value = Number(event.target.value)
                                setLastMonth(value)
                                setFirstMonth((previous) => Math.min(previous, value))
                            }}
                        >
                            {monthLabels.map((label, index) => (
                                <option
                                    key={label}
                                    value={index}
                                >
                                    {label}
                                </option>
                            ))}
                        </select>
                    </div>
                </div>

                <button
                    type="button"
                    className="btn sec sm"
                    disabled={!expandable}
                    onClick={() => setAll(true)}
                >
                    Abrir tudo
                </button>
                <button
                    type="button"
                    className="btn sec sm"
                    disabled={!expandable}
                    onClick={() => setAll(false)}
                >
                    Fechar tudo
                </button>
                <button
                    type="button"
                    className="btn sec sm"
                    disabled={!data || statement.isPlaceholderData}
                    title="Linhas, totais e médias do período, para abrir no Excel"
                    onClick={() => {
                        // Nunca exporta o relatório anterior enquanto o dos filtros atuais carrega.
                        if (!data || statement.isPlaceholderData) return
                        downloadCsv(cashFlowCsvFilename(data), cashFlowStatementCsv(data))
                        toast("Fluxo de caixa exportado.")
                    }}
                >
                    Exportar (.csv)
                </button>
                <button
                    type="button"
                    className="btn sec sm"
                    onClick={() => window.print()}
                >
                    Imprimir / PDF
                </button>
            </div>

            <div className="cards">
                {cards.map(([label, sub, row]) => (
                    <div
                        key={label}
                        className="card"
                    >
                        <div className="lb">{label}</div>
                        <div className={row && row.total.startsWith("-") ? "vl neg" : "vl"}>
                            {row ? formatExactCurrency(row.total) : "—"}
                        </div>
                        <div className="sub">{sub}</div>
                    </div>
                ))}
            </div>

            <div className="panel">
                <h2>Fluxo de caixa {year} – operacional, investimento e financiamento</h2>
                <p className="help">
                    {cashFlowModeNote(mode)} A atividade de cada categoria é definida em Cadastros ›
                    Plano de contas. Clique em ▸ para abrir as linhas
                    {drill && linesBy === "CATEGORY" ? " e em um valor para ver os títulos" : ""}.
                    {linesBy === "CATEGORY" && !drill
                        ? " Categorias e títulos aparecem na visão mensal, em \"Só realizado\" ou \"Só em aberto\"."
                        : ""}
                    {balanceNote ? ` ${balanceNote}` : ""}
                </p>

                {statement.isError ? (
                    <QueryError
                        error={statement.error}
                        messages={errorMessages}
                        fallback="Não foi possível carregar o fluxo mensal."
                        onRetry={() => statement.refetch()}
                    />
                ) : !data ? (
                    <div className="empty">Carregando…</div>
                ) : (
                    <div
                        className="mtx"
                        tabIndex={0}
                        style={statement.isPlaceholderData ? { opacity: 0.6 } : undefined}
                    >
                        <table>
                            <thead>
                                <tr>
                                    <th>Fluxo de caixa</th>
                                    {columns.map((column) => (
                                        <th
                                            key={column.firstMonth}
                                            className="n"
                                        >
                                            {cashFlowColumnLabel(column, data.view)}
                                            {data.view === "MONTH" && year === currentYear && column.firstMonth === currentMonth ? " •" : ""}
                                        </th>
                                    ))}
                                    <th className="n">
                                        {data.fromMonth === 1 && data.toMonth === 12 ? "Total" : "Total do período"}
                                    </th>
                                    <th className="n med">Média mensal</th>
                                </tr>
                            </thead>

                            <tbody>
                                {totalRow("Saldo inicial", data.openingBalance, balanceNote || undefined)}

                                {activities.map(({ activity, names }) => {
                                    const rows = activityRows(activity)

                                    return (
                                        <Fragment key={activity}>
                                            {totalRow(
                                                <span
                                                    style={{ color: "var(--gold)" }}
                                                    title="Entradas menos saídas desta atividade"
                                                >
                                                    {names[0]}
                                                </span>,
                                                rows?.net,
                                            )}

                                            {directions.map((direction, directionIndex) => {
                                                const key = `${activity}|${direction}`
                                                const row = direction === "INCOME" ? rows?.income : rows?.expense

                                                return (
                                                    <Fragment key={direction}>
                                                        <tr className="grp">
                                                            <td>
                                                                {expandable ? (
                                                                    <span
                                                                        className="tog"
                                                                        role="button"
                                                                        tabIndex={0}
                                                                        onClick={() => toggle(key)}
                                                                        onKeyDown={(event) => {
                                                                            if (event.key === "Enter" || event.key === " ") {
                                                                                event.preventDefault()
                                                                                toggle(key)
                                                                            }
                                                                        }}
                                                                    >
                                                                        {open[key] ? "▾" : "▸"}
                                                                    </span>
                                                                ) : null}
                                                                {names[1 + directionIndex]}
                                                            </td>
                                                            <ValueCells row={row} />
                                                        </tr>

                                                        {open[key] && linesBy === "COST" && rows
                                                            ? costRows(rows, direction).map(([label, costRow]) => (
                                                                <tr
                                                                    key={label}
                                                                    className="sub"
                                                                >
                                                                    <td style={{ paddingLeft: 52 }}>{label}</td>
                                                                    <ValueCells row={costRow} />
                                                                </tr>
                                                            ))
                                                            : null}

                                                        {open[key] && linesBy === "CATEGORY" && drill && mode !== "ALL" && data.view === "MONTH" ? (
                                                            <MonthlyCashCategoryRows
                                                                companyId={companyId}
                                                                year={year}
                                                                direction={direction}
                                                                state={mode}
                                                                activity={activity}
                                                                monthIndexes={columns.map((column) => column.firstMonth - 1)}
                                                                pendingColumns={2}
                                                                resultCenterId={center || undefined}
                                                                onOpenTitles={(target) =>
                                                                    openTitles(activity, direction, target)
                                                                }
                                                            />
                                                        ) : null}
                                                    </Fragment>
                                                )
                                            })}

                                            {activity === "INVESTING"
                                                ? totalRow("= Fluxo de caixa livre (operacional + investimento)", data.freeCashFlow)
                                                : null}
                                        </Fragment>
                                    )
                                })}

                                {totalRow("= Variação do caixa", data.variation)}
                                {totalRow("Saldo final", data.closingBalance, balanceNote || undefined)}
                            </tbody>
                        </table>
                    </div>
                )}
            </div>

            {titlesTarget ? (
                <MonthlyCashTitlesDialog
                    key={JSON.stringify(titlesTarget.filter)}
                    companyId={companyId}
                    filter={titlesTarget.filter}
                    title={titlesTarget.title}
                    onClose={() => setTitlesTarget(null)}
                />
            ) : null}
        </>
    )
}
