import { apiRequest } from "../../../lib/api/api-client.ts"
import type {
    InventoryInitialStock,
    InventoryProduct,
    InventoryProductPage,
    InventoryProductValues,
} from "../types/inventory-product.types.ts"
import type {
    InventoryProductImportApplyResult,
    InventoryProductImportPreview,
    InventoryProductImportRow,
} from "../types/inventory-product-import.types.ts"

export const INVENTORY_PRODUCTS_PAGE_SIZE = 50

function path(companyId: string) {
    return `/api/companies/${encodeURIComponent(companyId)}/inventory/products`
}

export function listInventoryProducts(
    companyId: string,
    filters: { search: string; active: "" | "true" | "false" },
    page: number,
    signal?: AbortSignal,
) {
    const params = new URLSearchParams({
        page: String(page),
        size: String(INVENTORY_PRODUCTS_PAGE_SIZE),
    })

    if (filters.search.trim()) params.set("search", filters.search.trim())
    if (filters.active) params.set("active", filters.active)

    return apiRequest<InventoryProductPage>(`${path(companyId)}?${params}`, {
        signal,
        cache: "no-store",
    })
}

export function createInventoryProduct(
    companyId: string,
    values: InventoryProductValues,
    initialStock?: InventoryInitialStock | null,
) {
    return apiRequest<InventoryProduct>(path(companyId), {
        method: "POST",
        body: JSON.stringify(
            initialStock
                ? { ...values, expectedVersion: null, initialStock }
                : { ...values, expectedVersion: null },
        ),
    })
}

export function updateInventoryProduct(
    companyId: string,
    product: InventoryProduct,
    values: InventoryProductValues,
) {
    return apiRequest<InventoryProduct>(
        `${path(companyId)}/${encodeURIComponent(product.id)}`,
        {
            method: "PUT",
            body: JSON.stringify({ ...values, expectedVersion: product.version }),
        },
    )
}

export function deactivateInventoryProduct(companyId: string, product: InventoryProduct) {
    const params = new URLSearchParams({ expectedVersion: String(product.version) })

    return apiRequest<InventoryProduct>(
        `${path(companyId)}/${encodeURIComponent(product.id)}/deactivate?${params}`,
        { method: "POST" },
    )
}


export function previewInventoryProductImport(
    companyId: string,
    rows: InventoryProductImportRow[],
): Promise<InventoryProductImportPreview> {
    return apiRequest<InventoryProductImportPreview>(`${path(companyId)}/import/preview`, {
        method: "POST",
        body: JSON.stringify({ rows }),
    })
}

export function applyInventoryProductImport(
    companyId: string,
    rows: InventoryProductImportRow[],
): Promise<InventoryProductImportApplyResult> {
    return apiRequest<InventoryProductImportApplyResult>(`${path(companyId)}/import/apply`, {
        method: "POST",
        body: JSON.stringify({ rows }),
    })
}
