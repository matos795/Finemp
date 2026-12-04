import type { InventoryAdjustmentType } from "./inventory-adjustment.types.ts"

export type InventoryKardexOrigin = "MANUAL_ADJUSTMENT"

export interface InventoryKardexFilters {
    productId: string
    from: string
    to: string
    origin: "" | InventoryKardexOrigin
}

/** Linha calculada no backend (#751); decimais como texto exato. */
export interface InventoryKardexRow {
    movementId: string
    productId: string
    sku: string | null
    description: string
    unit: string
    date: string
    origin: InventoryKardexOrigin
    adjustmentType: InventoryAdjustmentType
    reason: string
    note: string | null
    quantityIn: string | null
    quantityOut: string | null
    balanceAfter: string
    unitCostApplied: string
    averageCostAfter: string
    version: number | null
}

export interface InventoryKardexSummary {
    currentBalance: string
    currentAverageCost: string
    filteredInboundQuantity: string
    filteredOutboundQuantity: string
    filteredInboundMovements: number
    filteredOutboundMovements: number
}

export interface InventoryKardexPage {
    partial: boolean
    coverage: string[]
    summary: InventoryKardexSummary | null
    items: InventoryKardexRow[]
    page: number
    size: number
    totalItems: number
    totalPages: number
}
