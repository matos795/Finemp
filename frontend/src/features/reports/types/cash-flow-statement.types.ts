import type { DecimalText } from "../../../lib/api/presentation-client.ts"

/** Realizado (pela baixa), só em aberto (pelo vencimento) ou os dois somados. */
export type CashFlowMode = "REALIZED" | "OPEN" | "ALL"

export type CashFlowView = "MONTH" | "QUARTER" | "YEAR"

export type CashFlowActivity = "OPERATING" | "INVESTING" | "FINANCING"

/** Valores por coluna, total do período e média mensal (null nas linhas de saldo). */
export interface CashFlowRow {
    values: DecimalText[]
    total: DecimalText
    average: DecimalText | null
}

export interface CashFlowColumn {
    firstMonth: number
    lastMonth: number
}

export interface CashFlowActivityRows {
    activity: CashFlowActivity
    income: CashFlowRow
    expense: CashFlowRow
    net: CashFlowRow
    incomeFixed: CashFlowRow
    incomeVariable: CashFlowRow
    expenseFixed: CashFlowRow
    expenseVariable: CashFlowRow
}

/** `GET …/financial-reports/monthly-cash-flow` (#664): tudo calculado no servidor. */
export interface MonthlyCashFlowStatement {
    year: number
    fromMonth: number
    toMonth: number
    mode: CashFlowMode
    view: CashFlowView
    columns: CashFlowColumn[]
    activities: CashFlowActivityRows[]
    freeCashFlow: CashFlowRow
    variation: CashFlowRow
    openingBalance: CashFlowRow | null
    closingBalance: CashFlowRow | null
    balanceUnavailableReason: "MODE" | "PERMISSION" | "CENTER" | null
}

export interface MonthlyCashFlowQuery {
    year: number
    fromMonth: number
    toMonth: number
    mode: CashFlowMode
    view: CashFlowView
    /** Centro de resultado: inclui os subcentros (#674). */
    resultCenterId?: string
}
