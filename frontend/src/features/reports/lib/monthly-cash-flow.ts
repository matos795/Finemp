/**
 * Rótulos e regras de exibição do Fluxo mensal (#664). Os números vêm
 * prontos do servidor; aqui só se decide o que mostrar e como chamar.
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */
import { buildCsv, decimalTextToCsv, type CsvValue } from "../../../lib/export/csv.ts"
import type {
    CashFlowColumn,
    CashFlowRow,
    CashFlowMode,
    CashFlowView,
    MonthlyCashFlowStatement,
} from "../types/cash-flow-statement.types.ts"

const MONTHS = ["Jan", "Fev", "Mar", "Abr", "Mai", "Jun", "Jul", "Ago", "Set", "Out", "Nov", "Dez"]

/** Cabeçalho da coluna: mês, trimestre (recortado pelo período) ou o período inteiro. */
export function cashFlowColumnLabel(column: CashFlowColumn, view: CashFlowView): string {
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

export function cashFlowModeNote(mode: CashFlowMode): string {
    switch (mode) {
        case "REALIZED":
            return "Somente o que já foi pago ou recebido, pela data do pagamento."
        case "OPEN":
            return "Somente títulos em aberto, pelo vencimento."
        default:
            return "O que já foi pago ou recebido (pela data do pagamento) somado aos títulos em aberto (pelo vencimento)."
    }
}

/** Por que as linhas de saldo aparecem vazias: nunca se estima um saldo. */
export function cashFlowBalanceNote(statement: Pick<MonthlyCashFlowStatement, "balanceUnavailableReason">): string {
    switch (statement.balanceUnavailableReason) {
        case "MODE":
            return "Saldos aparecem em \"Só realizado\": nos demais modos não há saldo projetado homologado."
        case "PERMISSION":
            return "Saldos exigem acesso às contas bancárias desta empresa."
        case "CENTER":
            return "Saldos não se aplicam a um centro de resultado: as contas bancárias são da empresa toda."
        default:
            return ""
    }
}

/**
 * Categorias e títulos detalham um mês de realizado ou de em aberto; na visão
 * trimestral/anual ou em "Realizado + em aberto" o detalhe não se aplica.
 */
export function canDrillCategories(view: CashFlowView, mode: CashFlowMode): boolean {
    return view === "MONTH" && mode !== "ALL"
}

const ACTIVITY_NAMES: Record<string, [string, string, string]> = {
    OPERATING: ["Fluxo operacional", "Recebimentos operacionais", "(−) Pagamentos operacionais"],
    INVESTING: ["Fluxo de investimento", "Entradas (venda de bens, resgates)", "(−) Investimentos (capex)"],
    FINANCING: ["Fluxo de financiamento", "Entradas (empréstimos, aportes)", "(−) Saídas (parcelas, lucros, retiradas)"],
}

function csvRow(label: string, row: CashFlowRow | null, columns: number): CsvValue[] {
    if (!row) return [label, ...Array.from({ length: columns + 2 }, () => "")]

    return [
        label,
        ...row.values.map((value) => ({ number: decimalTextToCsv(value) })),
        { number: decimalTextToCsv(row.total) },
        row.average === null ? "" : { number: decimalTextToCsv(row.average) },
    ]
}

/** CSV na ordem da tela, com os valores do servidor (sem o "=" que o Excel leria como fórmula). */
export function cashFlowStatementCsv(statement: MonthlyCashFlowStatement): string {
    const columns = statement.columns.length
    const rows: CsvValue[][] = [csvRow("Saldo inicial", statement.openingBalance, columns)]

    for (const activity of statement.activities) {
        const [title, income, expense] = ACTIVITY_NAMES[activity.activity]
        rows.push(csvRow(title, activity.net, columns))
        rows.push(csvRow(income, activity.income, columns))
        rows.push(csvRow(expense, activity.expense, columns))
        if (activity.activity === "INVESTING") rows.push(csvRow("Fluxo de caixa livre (operacional + investimento)", statement.freeCashFlow, columns))
    }

    rows.push(csvRow("Variação do caixa", statement.variation, columns))
    rows.push(csvRow("Saldo final", statement.closingBalance, columns))

    return buildCsv(
        [
            "Fluxo de caixa",
            ...statement.columns.map((column) => cashFlowColumnLabel(column, statement.view)),
            "Total do período",
            "Média mensal",
        ],
        rows,
    )
}

export function cashFlowCsvFilename(statement: Pick<MonthlyCashFlowStatement, "year" | "fromMonth" | "toMonth" | "mode">): string {
    const pad = (month: number) => String(month).padStart(2, "0")
    const mode = statement.mode === "REALIZED" ? "realizado" : statement.mode === "OPEN" ? "em-aberto" : "realizado-e-aberto"

    return `fluxo-de-caixa-${statement.year}-${pad(statement.fromMonth)}-a-${pad(statement.toMonth)}-${mode}.csv`
}
