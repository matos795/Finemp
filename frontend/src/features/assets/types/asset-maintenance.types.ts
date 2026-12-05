import type { PageResponse } from "../../../lib/api/pagination.types.ts"

export interface AssetMaintenance {
    id: string
    maintenanceDate: string
    description: string
    amount: string | null
    odometerKm: number | null
    version: number
    createdAt: string
    updatedAt: string
}

export type AssetMaintenancePage = PageResponse<AssetMaintenance>

export interface AssetMaintenanceRequest {
    expectedVersion: number | null
    expectedAssetVersion: number | null
    maintenanceDate: string
    description: string
    amount: string | null
    odometerKm: number | null
    markAssetInMaintenance: boolean
}
