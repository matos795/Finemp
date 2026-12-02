/**
 * Rótulos e regras de exibição do Fluxo mensal (#664). Os números vêm
 * prontos do servidor; aqui só se decide o que mostrar e como chamar.
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */
import type {
    CashFlowColumn,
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
