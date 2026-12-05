import { apiRequest } from "../../../lib/api/api-client.ts"
import type {
    Asset,
    AssetFilter,
    AssetDisposalRequest,
    AssetPage,
    AssetSummary,
    AssetValues,
} from "../types/asset.types.ts"
import type {
    AssetImportApplyResult,
    AssetImportPreview,
    AssetImportRow,
} from "../types/asset-import.types.ts"
import type {
    AssetMaintenancePage,
    AssetMaintenanceRequest,
    AssetMaintenance,
} from "../types/asset-maintenance.types.ts"

export const ASSETS_PAGE_SIZE = 50

function assetsPath(companyId: string) {
    return `/api/companies/${encodeURIComponent(companyId)}/assets`
}

export function listAssets(
    companyId: string,
    filter: AssetFilter,
    page: number,
    signal?: AbortSignal,
): Promise<AssetPage> {
    const params = new URLSearchParams({
        page: String(page),
        size: String(ASSETS_PAGE_SIZE),
    })

    const search = filter.search.trim()
    if (search) params.set("search", search)
    if (filter.status) params.set("status", filter.status)
    if (filter.category) params.set("category", filter.category)

    return apiRequest<AssetPage>(
        `${assetsPath(companyId)}?${params}`,
        { signal, cache: "no-store" },
    )
}

export function getAsset(
    companyId: string,
    assetId: string,
    signal?: AbortSignal,
): Promise<Asset> {
    return apiRequest<Asset>(
        `${assetsPath(companyId)}/${encodeURIComponent(assetId)}`,
        { signal, cache: "no-store" },
    )
}

export function getAssetSummary(
    companyId: string,
    signal?: AbortSignal,
): Promise<AssetSummary> {
    return apiRequest<AssetSummary>(
        `${assetsPath(companyId)}/summary`,
        { signal, cache: "no-store" },
    )
}

export function createAsset(
    companyId: string,
    values: AssetValues,
): Promise<Asset> {
    return apiRequest<Asset>(assetsPath(companyId), {
        method: "POST",
        body: JSON.stringify({
            ...values,
            expectedVersion: null,
        }),
    })
}

export function updateAsset(
    companyId: string,
    asset: Asset,
    values: AssetValues,
): Promise<Asset> {
    return apiRequest<Asset>(
        `${assetsPath(companyId)}/${encodeURIComponent(asset.id)}`,
        {
            method: "PUT",
            body: JSON.stringify({
                ...values,
                expectedVersion: asset.version,
            }),
        },
    )
}

export function disposeAsset(
    companyId: string,
    assetId: string,
    request: AssetDisposalRequest,
): Promise<Asset> {
    return apiRequest<Asset>(
        `${assetsPath(companyId)}/${encodeURIComponent(assetId)}/disposal`,
        {
            method: "POST",
            body: JSON.stringify(request),
        },
    )
}

export function reverseAssetDisposal(
    companyId: string,
    asset: Pick<Asset, "id" | "version">,
): Promise<Asset> {
    return apiRequest<Asset>(
        `${assetsPath(companyId)}/${encodeURIComponent(asset.id)}/disposal/reversal`,
        {
            method: "POST",
            body: JSON.stringify({ expectedVersion: asset.version }),
        },
    )
}


export function previewAssetImport(
    companyId: string,
    rows: AssetImportRow[],
): Promise<AssetImportPreview> {
    return apiRequest<AssetImportPreview>(`${assetsPath(companyId)}/import/preview`, {
        method: "POST",
        body: JSON.stringify({ rows }),
    })
}

export function applyAssetImport(
    companyId: string,
    rows: AssetImportRow[],
): Promise<AssetImportApplyResult> {
    return apiRequest<AssetImportApplyResult>(`${assetsPath(companyId)}/import/apply`, {
        method: "POST",
        body: JSON.stringify({ rows }),
    })
}


export function listAssetMaintenances(
    companyId: string,
    assetId: string,
    page = 0,
    signal?: AbortSignal,
): Promise<AssetMaintenancePage> {
    const params = new URLSearchParams({
        page: String(page),
        size: "50",
    })
    return apiRequest<AssetMaintenancePage>(
        `${assetsPath(companyId)}/${encodeURIComponent(assetId)}/maintenances?${params}`,
        { signal, cache: "no-store" },
    )
}

export function createAssetMaintenance(
    companyId: string,
    assetId: string,
    request: AssetMaintenanceRequest,
): Promise<AssetMaintenance> {
    return apiRequest<AssetMaintenance>(
        `${assetsPath(companyId)}/${encodeURIComponent(assetId)}/maintenances`,
        {
            method: "POST",
            body: JSON.stringify(request),
        },
    )
}

export function updateAssetMaintenance(
    companyId: string,
    assetId: string,
    maintenanceId: string,
    request: AssetMaintenanceRequest,
): Promise<AssetMaintenance> {
    return apiRequest<AssetMaintenance>(
        `${assetsPath(companyId)}/${encodeURIComponent(assetId)}/maintenances/${encodeURIComponent(maintenanceId)}`,
        {
            method: "PUT",
            body: JSON.stringify(request),
        },
    )
}
