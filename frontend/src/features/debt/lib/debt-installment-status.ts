import type { DebtInstallmentStatus } from "../types/debt.types"

/**
 * Situação derivada da parcela (#772): vem dos lançamentos vinculados, nunca é gravada.
 * SCHEDULED = parcela ainda sem lançamento vinculado.
 */
const labels: Record<DebtInstallmentStatus, string> = {
    SCHEDULED: "Sem lançamento",
    OPEN: "Em aberto",
    OVERDUE: "Vencida",
    PAID: "Paga",
}

const badges: Record<DebtInstallmentStatus, string> = {
    SCHEDULED: "badge b-neu",
    OPEN: "badge b-warn",
    OVERDUE: "badge b-bad",
    PAID: "badge b-ok",
}

export function debtInstallmentStatusLabel(status: DebtInstallmentStatus | null | undefined): string {
    return status ? labels[status] ?? "—" : "—"
}

export function debtInstallmentStatusBadge(status: DebtInstallmentStatus | null | undefined): string {
    return status ? badges[status] ?? "badge b-neu" : "badge b-neu"
}
