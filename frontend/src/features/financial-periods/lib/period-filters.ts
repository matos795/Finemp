/**
 * Filtros de períodos financeiros (#611) sobre o contrato oficial
 * (`from`, `to` em YYYY-MM e `closed`). Nenhuma regra de período é
 * decidida aqui: o backend valida e filtra.
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */

export type PeriodStatusFilter = "all" | "closed" | "open"

export interface PeriodFilters {
    from: string
    to: string
    status: PeriodStatusFilter
}

export const emptyPeriodFilters: PeriodFilters = { from: "", to: "", status: "all" }

export const PERIOD_STATUS_FILTERS: { value: PeriodStatusFilter; label: string }[] = [
    { value: "all", label: "Todos" },
    { value: "closed", label: "Fechados" },
    { value: "open", label: "Abertos" },
]

export function periodFiltersActive(filters: PeriodFilters): boolean {
    return Boolean(filters.from || filters.to || filters.status !== "all")
}

/** YYYY-MM compara corretamente como texto. */
export function periodFilterError(filters: PeriodFilters): string {
    if (filters.from && filters.to && filters.from > filters.to) {
        return "O mês em De deve ser anterior ou igual ao mês em Até."
    }

    return ""
}

export function periodsEmptyMessage(filtered: boolean): string {
    return filtered
        ? "Nenhum período corresponde aos filtros. Ajuste ou limpe o filtro."
        : "Nenhum fechamento foi registrado. Um período aberto só passa a ter estado persistido quando participa de um comando formal."
}

const ACTION_LABELS: Record<string, string> = {
    FINANCIAL_PERIOD_CLOSED: "Fechamento",
    FINANCIAL_PERIOD_REOPENED: "Reabertura",
}

export function periodActionLabel(action: string): string {
    return ACTION_LABELS[action] ?? action
}
