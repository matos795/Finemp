/**
 * Filtros de Cadastros › Contas bancárias (#613) sobre o contrato oficial
 * (`search`, `type`, `active`). A filtragem é feita pelo servidor.
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */
import type { BankAccountType } from "../types/bank-account.types"

export interface BankAccountFilter {
    search: string
    type: "" | BankAccountType
    active: "" | "true" | "false"
}

/** Padrão: todas as contas, ativas e inativas, como a tela sempre mostrou. */
export const defaultBankAccountFilter: BankAccountFilter = { search: "", type: "", active: "" }

export const BANK_ACCOUNT_STATUS_FILTERS: { value: BankAccountFilter["active"]; label: string }[] = [
    { value: "", label: "Todas" },
    { value: "true", label: "Ativas" },
    { value: "false", label: "Inativas" },
]

export function bankAccountFilterActive(filter: BankAccountFilter): boolean {
    return Boolean(filter.search.trim() || filter.type || filter.active)
}

export function bankAccountListParams(
    pagination: { page: number; size: number },
    filter: BankAccountFilter = defaultBankAccountFilter,
): URLSearchParams {
    const params = new URLSearchParams({
        page: String(pagination.page),
        size: String(pagination.size),
    })
    const search = filter.search.trim()

    if (search) params.set("search", search)
    if (filter.type) params.set("type", filter.type)
    if (filter.active) params.set("active", filter.active)

    return params
}

export function bankAccountsEmptyMessage(filtered: boolean): string {
    return filtered ? "Nenhuma conta corresponde aos filtros. Ajuste ou limpe o filtro." : "Nenhuma conta cadastrada."
}
