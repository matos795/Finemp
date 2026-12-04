import { formatPreciseDecimal } from "../../../lib/formatters/decimal.ts"
import type { InventoryAdjustmentType } from "../types/inventory-adjustment.types.ts"
import type { InventoryKardexFilters, InventoryKardexPage } from "../types/inventory-kardex.types.ts"

/** Texto obrigatório enquanto o Kardex for parcial (#751). */
export const KARDEX_COVERAGE_NOTICE =
    "Cobertura atual: ajustes manuais. Lançamentos com itens e NF-e serão adicionados quando essas integrações estiverem disponíveis."

/**
 * Quantidade exata da API no padrão pt-BR, sem casas inúteis ("15.000" → "15",
 * "1234.500" → "1.234,5"), como o fmtQ da referência — sem converter para número.
 */
export function formatKardexQuantity(value: string | null): string {
    if (value === null) return ""
    const match = /^(-?)(\d+)(?:\.(\d+))?$/.exec(value.trim())
    if (!match) return value

    const [, sign, integerPart, fractionPart = ""] = match
    const integer = integerPart.replace(/^0+(?=\d)/, "").replace(/\B(?=(\d{3})+(?!\d))/g, ".")
    const fraction = fractionPart.replace(/0+$/, "")
    const isZero = /^0+$/.test(integerPart + fractionPart)

    return `${isZero ? "" : sign}${integer}${fraction ? `,${fraction}` : ""}`
}

/** Custo com até 4 casas, como veio do backend ("1.7244" → "R$ 1,7244"). */
export function formatKardexCost(value: string): string {
    const formatted = formatPreciseDecimal(value)

    return formatted.startsWith("-") ? `-R$ ${formatted.slice(1)}` : `R$ ${formatted}`
}

const typeLabels: Record<InventoryAdjustmentType, string> = {
    COUNT: "Inventário",
    INBOUND: "Entrada",
    OUTBOUND: "Saída",
}

export function kardexAdjustmentTypeLabel(type: InventoryAdjustmentType): string {
    return typeLabels[type] ?? type
}

/**
 * Sob ["inventory-adjustments", companyId]: o modal de ajuste já invalida essa
 * raiz, então o Kardex é recarregado sem regra extra no React.
 */
export function inventoryKardexQueryKey(
    companyId: string,
    filters: InventoryKardexFilters,
    page: number,
) {
    return ["inventory-adjustments", companyId, "kardex", filters, page] as const
}

/**
 * Mantém a página anterior visível apenas ao paginar com os mesmos filtros.
 * Trocar produto, período ou origem não pode exibir saldo/resumo de outro
 * recorte rotulado com o produto novo enquanto a consulta carrega.
 */
export function kardexPlaceholder(
    filters: InventoryKardexFilters,
    previous: InventoryKardexPage | undefined,
    previousQuery: { queryKey: readonly unknown[] } | undefined,
): InventoryKardexPage | undefined {
    if (!previous || !previousQuery) return undefined
    const previousFilters = previousQuery.queryKey[3] as InventoryKardexFilters | undefined
    if (!previousFilters) return undefined
    const same =
        previousFilters.productId === filters.productId &&
        previousFilters.from === filters.from &&
        previousFilters.to === filters.to &&
        previousFilters.origin === filters.origin
    return same ? previous : undefined
}
