import type { DecimalText } from "../../../lib/api/presentation-client.ts"
import type { OperationalDreLine } from "../lib/dre-structure.ts"

export type DreView = "MONTH" | "QUARTER" | "YEAR"

export interface DreColumn {
    firstMonth: number
    lastMonth: number
}

/** Valores por coluna, total, média mensal e AV% (sobre a receita líquida do período). */
export interface DreRow {
    values: DecimalText[]
    total: DecimalText
    average: DecimalText
    verticalPercent: DecimalText | null
}

/** Margem (%) por coluna e no total; null quando a receita líquida é zero. */
export interface DreMarginRow {
    values: (DecimalText | null)[]
    total: DecimalText | null
}

export interface DreCategoryRow {
    categoryId: string
    code: string
    name: string
    row: DreRow
}

export interface DreLineRows {
    line: OperationalDreLine
    row: DreRow
    categories: DreCategoryRow[]
}

/** `GET …/operational-dre/statement` (#666): tudo calculado no servidor. */
export interface OperationalDreStatement {
    year: number
    fromMonth: number
    toMonth: number
    view: DreView
    partial: boolean
    coverage: string[]
    columns: DreColumn[]
    lines: DreLineRows[]
    subtotals: {
        netRevenue: DreRow
        grossProfit: DreRow
        ebitda: DreRow
        ebit: DreRow
        profitBeforeTax: DreRow
        netResult: DreRow
    }
    operatingExpenses: DreRow
    financialResult: DreRow
    margins: {
        gross: DreMarginRow
        ebitda: DreMarginRow
        net: DreMarginRow
    }
}

export interface DreStatementQuery {
    year: number
    fromMonth: number
    toMonth: number
    view: DreView
    /** Centro de resultado: inclui os subcentros (#674). */
    resultCenterId?: string
}
