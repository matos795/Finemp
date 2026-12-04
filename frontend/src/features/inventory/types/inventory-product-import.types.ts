export type InventoryProductImportStatus =
    | "READY"
    | "ALREADY_EXISTS"
    | "CONFLICTING_DUPLICATE"
    | "INVALID_ROW"

export interface InventoryProductImportRow {
    sku: string
    description: string
    unit: string
    salePrice: string
    minimumQuantity: string
    ncm?: string
    ean?: string
    initialStockQuantity?: string
    initialStockUnitCost?: string
    initialStockDate?: string
}

export interface InventoryProductImportPreviewRow {
    rowNumber: number
    sku: string
    description: string
    status: InventoryProductImportStatus
}

export interface InventoryProductImportPreview {
    ready: number
    alreadyExists: number
    invalid: number
    rows: InventoryProductImportPreviewRow[]
}

export interface InventoryProductImportApplyResult {
    created: number
    alreadyExists: number
}
