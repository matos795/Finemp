import { apiRequest } from "../../../lib/api/api-client.ts"
import type {
    InventoryAdjustment,
    InventoryAdjustmentRequest,
} from "../types/inventory-adjustment.types.ts"

export function createInventoryAdjustment(
    companyId: string,
    request: InventoryAdjustmentRequest,
) {
    return apiRequest<InventoryAdjustment>(
        `/api/companies/${encodeURIComponent(companyId)}/inventory/adjustments`,
        {
            method: "POST",
            body: JSON.stringify(request),
        },
    )
}
