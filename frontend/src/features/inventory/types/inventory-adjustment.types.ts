export type InventoryAdjustmentType = "COUNT" | "INBOUND" | "OUTBOUND"

/** Corpo de POST/PUT /inventory/adjustments (InventoryAdjustmentRequest, #741). */
export interface InventoryAdjustmentRequest {
    productId: string
    type: InventoryAdjustmentType
    adjustmentDate: string
    quantity: string | null
    countedQuantity: string | null
    unitCost: string | null
    reason: string
    note: string | null
    expectedVersion: number | null
}

/** InventoryAdjustmentResponse (#741); decimais como texto exato. */
export interface InventoryAdjustment {
    id: string
    productId: string
    adjustmentDate: string
    type: InventoryAdjustmentType
    quantityDelta: string
    unitCost: string | null
    reason: string
    note: string | null
    version: number
    createdAt: string
    updatedAt: string
}
