/**
 * Alertas da barra de ações (#672). Por enquanto, só títulos vencidos, com
 * quantidade e valor como o aging do servidor os envia; nada é estimado.
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */

export interface AgingSummary {
    direction: "INCOME" | "EXPENSE"
    overdueCount: number
    overdueAmount: string
}

export interface HeaderAlert {
    id: "payables" | "receivables"
    label: string
    count: number
    amount: string
    path: string
}

/** Um alerta por direção com vencidos; ordem: a pagar, depois a receber. */
export function overdueAlerts(
    payables: AgingSummary | null | undefined,
    receivables: AgingSummary | null | undefined,
): HeaderAlert[] {
    const alerts: HeaderAlert[] = []

    if (payables && payables.overdueCount > 0) {
        alerts.push({
            id: "payables",
            label: payables.overdueCount === 1 ? "conta a pagar vencida" : "contas a pagar vencidas",
            count: payables.overdueCount,
            amount: payables.overdueAmount,
            path: "/reports/payables",
        })
    }

    if (receivables && receivables.overdueCount > 0) {
        alerts.push({
            id: "receivables",
            label: receivables.overdueCount === 1 ? "conta a receber vencida" : "contas a receber vencidas",
            count: receivables.overdueCount,
            amount: receivables.overdueAmount,
            path: "/reports/receivables",
        })
    }

    return alerts
}

/** Número do contador: quantidade de títulos (não valores). Acima de 99 vira "99+". */
export function alertBadge(alerts: readonly HeaderAlert[]): string | null {
    const total = alerts.reduce((sum, alert) => sum + alert.count, 0)

    if (total === 0) return null

    return total > 99 ? "99+" : String(total)
}
