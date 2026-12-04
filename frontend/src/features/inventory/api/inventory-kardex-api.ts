import { apiRequest } from "../../../lib/api/api-client.ts"
import type {
    InventoryKardexFilters,
    InventoryKardexPage,
} from "../types/inventory-kardex.types.ts"

export const INVENTORY_KARDEX_PAGE_SIZE = 50

export function listInventoryKardex(
    companyId: string,
    filters: InventoryKardexFilters,
    page: number,
    signal?: AbortSignal,
) {
    const params = new URLSearchParams({
        page: String(page),
        size: String(INVENTORY_KARDEX_PAGE_SIZE),
    })

    if (filters.productId) params.set("productId", filters.productId)
    if (filters.from) params.set("from", filters.from)
    if (filters.to) params.set("to", filters.to)
    if (filters.origin) params.set("origin", filters.origin)

    return apiRequest<InventoryKardexPage>(
        `/api/companies/${encodeURIComponent(companyId)}/inventory/kardex?${params}`,
        { signal, cache: "no-store" },
    )
}
