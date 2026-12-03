import type { CashYear, DecimalText } from "../../../lib/api/presentation-client.ts"

export interface DashboardCashYearChartPoint {
    month: number
    label: string
    realIncome: DecimalText
    realExpense: DecimalText
    plotIncome: number
    plotExpense: number
}

const monthLabels = [
    "Jan", "Fev", "Mar", "Abr", "Mai", "Jun",
    "Jul", "Ago", "Set", "Out", "Nov", "Dez",
] as const

/**
 * Adapta o relatório anual já calculado pelo backend para coordenadas visuais.
 *
 * Os textos decimais originais permanecem no ponto para tooltip/valor exibido.
 * Number() é usado somente pela geometria SVG do Recharts; não é fonte de
 * cálculo financeiro, total, média ou valor mostrado ao usuário.
 */
export function dashboardCashYearChartData(
    cashYear: Pick<CashYear, "months">,
): DashboardCashYearChartPoint[] {
    return cashYear.months.map((item) => ({
        month: item.month,
        label: monthLabels[item.month - 1] ?? String(item.month),
        realIncome: item.realIncome,
        realExpense: item.realExpense,
        plotIncome: Number(item.realIncome),
        plotExpense: Number(item.realExpense),
    }))
}
