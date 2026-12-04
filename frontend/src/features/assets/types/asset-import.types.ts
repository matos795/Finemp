import type { AssetCategory } from "./asset.types.ts"

export type AssetImportStatus =
    | "READY"
    | "ALREADY_EXISTS"
    | "CONFLICTING_DUPLICATE"
    | "INVALID_ROW"

export interface AssetImportRow {
    assetTag: string
    description: string
    category: AssetCategory
    brandModel?: string
    serialNumber?: string
    acquisitionDate: string
    acquisitionValue: string
    quantity?: number
    location?: string
    responsible?: string
    usefulLifeMonths?: number
    residualPercent?: string
    depreciable?: boolean
    depreciationStartDate?: string
    warrantyUntil?: string
    notes?: string
}

export interface AssetImportPreviewRow {
    rowNumber: number
    assetTag: string
    description: string
    status: AssetImportStatus
}

export interface AssetImportPreview {
    ready: number
    alreadyExists: number
    invalid: number
    rows: AssetImportPreviewRow[]
}

export interface AssetImportApplyResult {
    created: number
    alreadyExists: number
}
