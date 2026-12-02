import { Fragment, useState } from "react"
import { QueryError } from "../../../components/finemp/query-error"
import { useToast } from "../../../components/finemp/toast-context"
import { downloadCsv } from "../../../lib/export/download-csv"
import {
    formatExactDecimalCell,
    isNegativeExactDecimal,
} from "../../../lib/formatters/decimal"
import { todayIso } from "../../../lib/formatters/local-date"
import { useCompanyAccess } from "../../companies/company-access-context"
import { monthLabels } from "../../reports/lib/calendar-labels"
import { OperationalDreEffectsDialog } from "../components/operational-dre-effects-dialog"
import { monthOf } from "../hooks/use-operational-dre"
import { useOperationalDreStatement } from "../hooks/use-operational-dre-statement"
import { useResultCenterFilter } from "../../reports/hooks/use-result-center-filter"
import {
    dreCsvFilename,
    dreColumnLabel,
    dreStatementCsv,
    formatDrePercent,
    hasDepreciation,
} from "../lib/dre-statement"
import {
    dreLineLabels,
    dreStructure,
    type OperationalDreLine,
} from "../lib/dre-structure"
import type {
    DreMarginRow,
    DreRow,
    DreView,
} from "../types/dre-statement.types"

const errorMessages = {
    400: "Confira o ano e o período.",
    403: "Você não tem acesso à DRE operacional desta empresa.",
    404: "A DRE operacional não está disponível neste ambiente.",
}

function amountClass(value: string) {
    return isNegativeExactDecimal(value) ? "n neg" : "n"
}

/** Total do período, média mensal e AV% de uma linha, como o servidor enviou. */
function SummaryCells({ row }: { row: DreRow }) {
    return (
        <>
            <td className={amountClass(row.total)}>{formatExactDecimalCell(row.total)}</td>
            <td className={`${amountClass(row.average)} med`}>{formatExactDecimalCell(row.average)}</td>
            <td className="n">{formatDrePercent(row.verticalPercent)}</td>
        </>
    )
}

function MarginCells({ margin }: { margin: DreMarginRow }) {
    return (
        <>
            {margin.values.map((value, index) => (
                <td
                    key={index}
                    className="n"
                    title={value === null ? "Sem receita líquida na coluna" : undefined}
                >
                    {formatDrePercent(value)}
                </td>
            ))}
            <td className="n">{formatDrePercent(margin.total)}</td>
            <td className="n med" />
            <td />
        </>
    )
}

/**
 * Relatórios › DRE (competência): DRE operacional (#41) limitada aos efeitos
 * dos lançamentos financeiros. Linhas, subtotais (F07), cabeçalhos, margens,
 * total, média, AV% e categorias vêm do demonstrativo do servidor (#666); os
 * efeitos de cada célula, de operational-dre/effects. Não é a DRE contábil
 * (Questor), que continua em Demais › DRE contábil (PA7).
 */
export function OperationalDrePage() {
    const { selectedCompany } =
        useCompanyAccess()
    const toast = useToast()

    const companyId = selectedCompany?.id
    const currentYear = Number(todayIso().slice(0, 4))

    const [year, setYear] = useState(currentYear)
    const [view, setView] = useState<DreView>("MONTH")
    const [firstMonth, setFirstMonth] = useState(0)
    const [lastMonth, setLastMonth] = useState(11)
    const [open, setOpen] = useState<Partial<Record<OperationalDreLine, boolean>>>({})
    const { center, setCenter, centers } = useResultCenterFilter(companyId)
    const [effectsTarget, setEffectsTarget] = useState<{
        month: string
        line: OperationalDreLine
        title: string
        resultCenterId?: string
    } | null>(null)

    const statement = useOperationalDreStatement(companyId, {
        year,
        fromMonth: firstMonth + 1,
        toMonth: lastMonth + 1,
        view,
        resultCenterId: center || undefined,
    })

    const data = statement.data
    const years = Array.from({ length: 6 }, (_, index) => currentYear + 1 - index)
    const columns = data?.columns ?? []
    const withDepreciation = data ? hasDepreciation(data) : false
    const expandableLines = (data?.lines ?? []).filter((line) => line.categories.length > 0)

    function setAll(value: boolean) {
        const next: Partial<Record<OperationalDreLine, boolean>> = {}
        expandableLines.forEach((line) => {
            next[line.line] = value
        })
        setOpen(next)
    }

    function exportCsv() {
        // Nunca exporta a DRE anterior enquanto a dos filtros atuais carrega.
        if (!data || statement.isPlaceholderData) return

        downloadCsv(dreCsvFilename(data), dreStatementCsv(data))
        toast("DRE exportada.")
    }

    return (
        <>
            <div className="filters">
                <div className="f">
                    <label htmlFor="drAno">Ano</label>
                    <select
                        id="drAno"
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
                    <label htmlFor="drCR">Centro de resultado</label>
                    <select
                        id="drCR"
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
                    disabled={expandableLines.length === 0}
                    onClick={() => setAll(true)}
                >
                    Abrir tudo
                </button>
                <button
                    type="button"
                    className="btn sec sm"
                    disabled={expandableLines.length === 0}
                    onClick={() => setAll(false)}
                >
                    Fechar tudo
                </button>
                <button
                    type="button"
                    className="btn sec sm"
                    disabled={!data || statement.isPlaceholderData}
                    title="Linhas, categorias, subtotais e margens do período, para abrir no Excel"
                    onClick={exportCsv}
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

            <div className="alert i">
                DRE operacional parcial: a cobertura atual considera apenas
                efeitos dos lançamentos financeiros (FINANCIAL_ENTRIES).
                Outras fontes operacionais ainda não estão integradas. Não é a
                DRE contábil, que continua em Demais › DRE contábil.
            </div>

            <div className="panel">
                <h2>DRE {year} – regime de competência</h2>
                <p className="help">
                    Os efeitos de competência entram no mês de <b>competência</b>.
                    Diferenças entre o valor nominal e o valor efetivamente pago
                    entram no mês da baixa como efeito financeiro. Lançamentos
                    cuja linha DRE efetiva é NAO ficam fora deste relatório.
                    Clique em ▸ para abrir as categorias
                    {view === "MONTH" ? " e em um valor para ver os efeitos" : ""}.
                    Margens e AV% usam a receita líquida como base.
                </p>

                {statement.isError ? (
                    <QueryError
                        error={statement.error}
                        messages={errorMessages}
                        fallback="Não foi possível carregar a DRE operacional."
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
                                    <th>DRE</th>
                                    {columns.map((column) => (
                                        <th
                                            key={column.firstMonth}
                                            className="n"
                                        >
                                            {dreColumnLabel(column, data.view)}
                                        </th>
                                    ))}
                                    <th className="n">
                                        {data.fromMonth === 1 && data.toMonth === 12 ? "Total" : "Total do período"}
                                    </th>
                                    <th className="n med">Média mensal</th>
                                    <th className="n">AV%</th>
                                </tr>
                            </thead>

                            <tbody>
                                {dreStructure.map((item) => {
                                    if (item.type === "line") {
                                        if (item.line === "DEP" && !withDepreciation) {
                                            return null
                                        }

                                        const line = data.lines.find((candidate) => candidate.line === item.line)
                                        if (!line) return null

                                        const label = dreLineLabels[item.line]
                                        const lineKey = item.line
                                        const canOpen = line.categories.length > 0

                                        return (
                                            <Fragment key={item.line}>
                                                <tr className={item.sub ? "sub" : "grp"}>
                                                    <td style={item.sub ? { paddingLeft: 28 } : undefined}>
                                                        {canOpen ? (
                                                            <span
                                                                className="tog"
                                                                role="button"
                                                                tabIndex={0}
                                                                onClick={() => setOpen((previous) => ({ ...previous, [lineKey]: !previous[lineKey] }))}
                                                                onKeyDown={(event) => {
                                                                    if (event.key === "Enter" || event.key === " ") {
                                                                        event.preventDefault()
                                                                        setOpen((previous) => ({ ...previous, [lineKey]: !previous[lineKey] }))
                                                                    }
                                                                }}
                                                            >
                                                                {open[lineKey] ? "▾" : "▸"}
                                                            </span>
                                                        ) : null}
                                                        {label}
                                                    </td>

                                                    {line.row.values.map((value, index) => {
                                                        const column = columns[index]

                                                        return (
                                                            <td
                                                                key={column.firstMonth}
                                                                className={amountClass(value)}
                                                            >
                                                                {data.view === "MONTH" && !statement.isPlaceholderData ? (
                                                                    <a
                                                                        href="#"
                                                                        style={{ color: "inherit", textDecoration: "none" }}
                                                                        onClick={(event) => {
                                                                            event.preventDefault()
                                                                            // O ano é o da DRE exibida (pode ser a anterior enquanto a nova carrega).
                                                                            setEffectsTarget({
                                                                                month: monthOf(data.year, column.firstMonth - 1),
                                                                                line: item.line,
                                                                                title: `${label} · ${monthLabels[column.firstMonth - 1]}/${data.year}`,
                                                                                resultCenterId: center || undefined,
                                                                            })
                                                                        }}
                                                                    >
                                                                        {formatExactDecimalCell(value)}
                                                                    </a>
                                                                ) : (
                                                                    formatExactDecimalCell(value)
                                                                )}
                                                            </td>
                                                        )
                                                    })}

                                                    <SummaryCells row={line.row} />
                                                </tr>

                                                {open[lineKey]
                                                    ? line.categories.map((category) => (
                                                        <tr
                                                            key={category.categoryId}
                                                            className="sub"
                                                        >
                                                            <td style={{ paddingLeft: item.sub ? 52 : 40 }}>
                                                                {category.code ? `${category.code} ${category.name}` : category.name}
                                                            </td>
                                                            {category.row.values.map((value, index) => (
                                                                <td
                                                                    key={index}
                                                                    className={amountClass(value)}
                                                                >
                                                                    {formatExactDecimalCell(value)}
                                                                </td>
                                                            ))}
                                                            <SummaryCells row={category.row} />
                                                        </tr>
                                                    ))
                                                    : null}
                                            </Fragment>
                                        )
                                    }

                                    if (item.type === "subtotal" || item.type === "group") {
                                        const row = item.type === "subtotal" ? data.subtotals[item.subtotal] : data[item.group]

                                        return (
                                            <tr
                                                key={item.label}
                                                className={item.type === "subtotal" ? "tot" : "grp"}
                                            >
                                                <td>{item.label}</td>
                                                {row.values.map((value, index) => (
                                                    <td
                                                        key={index}
                                                        className={amountClass(value)}
                                                    >
                                                        {formatExactDecimalCell(value)}
                                                    </td>
                                                ))}
                                                <SummaryCells row={row} />
                                            </tr>
                                        )
                                    }

                                    return (
                                        <tr
                                            key={item.label}
                                            className="sub"
                                        >
                                            <td style={{ fontStyle: "italic", color: "var(--blue)" }}>
                                                {item.label}
                                            </td>
                                            <MarginCells margin={data.margins[item.margin]} />
                                        </tr>
                                    )
                                })}
                            </tbody>
                        </table>
                    </div>
                )}
            </div>

            {effectsTarget ? (
                <OperationalDreEffectsDialog
                    key={`${effectsTarget.month}|${effectsTarget.line}`}
                    companyId={companyId}
                    month={effectsTarget.month}
                    line={effectsTarget.line}
                    title={effectsTarget.title}
                    resultCenterId={effectsTarget.resultCenterId}
                    onClose={() => setEffectsTarget(null)}
                />
            ) : null}
        </>
    )
}
