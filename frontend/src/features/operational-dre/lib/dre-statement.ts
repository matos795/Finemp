/**
 * Exibição e exportação da DRE do período (#666). Valores, margens e AV%
 * vêm prontos do servidor; aqui só há rótulos e formatação.
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */
import { buildCsv, decimalTextToCsv, type CsvValue } from "../../../lib/export/csv.ts"
import { dreLineLabels, dreStructure } from "./dre-structure.ts"
import type { DreColumn, DreRow, DreView, OperationalDreStatement } from "../types/dre-statement.types.ts"

const MONTHS = ["Jan", "Fev", "Mar", "Abr", "Mai", "Jun", "Jul", "Ago", "Set", "Out", "Nov", "Dez"]

export function dreColumnLabel(column: DreColumn, view: DreView): string {
    const first = MONTHS[column.firstMonth - 1]
    const last = MONTHS[column.lastMonth - 1]

    if (view === "MONTH") return first

    if (view === "QUARTER") {
        const quarter = Math.floor((column.firstMonth - 1) / 3) + 1
        const whole = column.firstMonth === (quarter - 1) * 3 + 1 && column.lastMonth === quarter * 3

        if (whole) return `${quarter}º tri`

        return column.firstMonth === column.lastMonth ? `${quarter}º tri (${first})` : `${quarter}º tri (${first}–${last})`
    }

    return column.firstMonth === 1 && column.lastMonth === 12 ? "Ano" : `${first}–${last}`
}

/** Percentual do servidor (uma casa), só trocando o separador; base zero fica "—". */
export function formatDrePercent(value: string | null | undefined): string {
    return value === null || value === undefined ? "—" : `${value.replace(".", ",")}%`
}

const zeroPattern = /^-?0+(?:\.0+)?$/

/** Depreciação só aparece quando há valor no período (como no protótipo). */
export function hasDepreciation(statement: Pick<OperationalDreStatement, "lines">): boolean {
    const dep = statement.lines.find((line) => line.line === "DEP")

    return Boolean(dep && [...dep.row.values, dep.row.total].some((value) => !zeroPattern.test(value)))
}

function amounts(row: DreRow): CsvValue[] {
    return [
        ...row.values.map((value) => ({ number: decimalTextToCsv(value) })),
        { number: decimalTextToCsv(row.total) },
        { number: decimalTextToCsv(row.average) },
        row.verticalPercent === null ? "" : { number: decimalTextToCsv(row.verticalPercent) },
    ]
}

/** CSV na ordem da tela: linhas, categorias de cada linha, subtotais, cabeçalhos e margens. */
export function dreStatementCsv(statement: OperationalDreStatement): string {
    const header = [
        "DRE",
        ...statement.columns.map((column) => dreColumnLabel(column, statement.view)),
        "Total do período",
        "Média mensal",
        "AV%",
    ]
    const rows: CsvValue[][] = []
    const withDepreciation = hasDepreciation(statement)

    for (const item of dreStructure) {
        if (item.type === "line") {
            if (item.line === "DEP" && !withDepreciation) continue

            const line = statement.lines.find((candidate) => candidate.line === item.line)
            if (!line) continue

            rows.push([dreLineLabels[item.line], ...amounts(line.row)])

            for (const category of line.categories) {
                const name = category.code ? `${category.code} ${category.name}` : category.name
                rows.push([`    ${name}`, ...amounts(category.row)])
            }
        } else if (item.type === "subtotal") {
            // "= Receita líquida" viraria fórmula no Excel: o CSV leva só o nome do subtotal.
            rows.push([item.label.replace(/^= /, ""), ...amounts(statement.subtotals[item.subtotal])])
        } else if (item.type === "group") {
            rows.push([item.label, ...amounts(statement[item.group])])
        } else {
            const margin = statement.margins[item.margin]
            rows.push([
                `${item.label} (%)`,
                ...margin.values.map((value) => (value === null ? "" : { number: decimalTextToCsv(value) })),
                margin.total === null ? "" : { number: decimalTextToCsv(margin.total) },
                "",
                "",
            ])
        }
    }

    return buildCsv(header, rows)
}

export function dreCsvFilename(statement: Pick<OperationalDreStatement, "year" | "fromMonth" | "toMonth">): string {
    const pad = (month: number) => String(month).padStart(2, "0")

    return `dre-operacional-${statement.year}-${pad(statement.fromMonth)}-a-${pad(statement.toMonth)}.csv`
}
