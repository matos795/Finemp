import { apiRequest } from "../../../lib/api/api-client.ts"

export type ResultCenterType = "GROUP" | "ANALYTICAL"

export interface ResultCenter {
    id: string
    companyId: string
    parentId: string | null
    code: string
    name: string
    active: boolean
    hasChildren: boolean
    version: number
    type: ResultCenterType
}

export interface ResultCenterPage {
    items: ResultCenter[]
    page: number
    size: number
    totalItems: number
    totalPages: number
}

export function listResultCenters(
    companyId: string,
    search = "",
    page = 0,
    size = 50,
) {
    const params = new URLSearchParams({
        search: search.trim(),
        page: String(page),
        size: String(size),
    })

    return apiRequest<ResultCenterPage>(
        `/api/companies/${companyId}/result-centers?${params.toString()}`,
    )
}

export async function listAllResultCenters(
    companyId: string,
) {
    const first = await listResultCenters(companyId, "", 0, 100)
    const items = [...first.items]

    for (let page = 1; page < first.totalPages; page += 1) {
        const next = await listResultCenters(companyId, "", page, 100)
        items.push(...next.items)
    }

    return items
}

export function createResultCenter(
    companyId: string,
    input: { code: string; name: string; type: ResultCenterType },
) {
    return apiRequest<ResultCenter>(
        `/api/companies/${companyId}/result-centers`,
        {
            method: "POST",
            body: JSON.stringify(input),
        },
    )
}

export function updateResultCenter(
    companyId: string,
    centerId: string,
    input: {
        name: string
        active: boolean
        expectedVersion: number
        type: ResultCenterType
    },
) {
    return apiRequest<ResultCenter>(
        `/api/companies/${companyId}/result-centers/${centerId}`,
        {
            method: "PUT",
            body: JSON.stringify(input),
        },
    )
}

/** `DELETE …/result-centers/{id}?version=` (#609): DELETED, ou DEACTIVATED se já tiver lançamentos. */
export function deleteResultCenter(companyId: string, center: Pick<ResultCenter, "id" | "version">) {
    const params = new URLSearchParams({ version: String(center.version) })

    return apiRequest<{ id: string; action: "DELETED" | "DEACTIVATED" }>(
        `/api/companies/${companyId}/result-centers/${encodeURIComponent(center.id)}?${params}`,
        { method: "DELETE" },
    )
}

/** `POST …/result-centers/suggested-plan` (#609): só com a estrutura vazia (409 PLAN_NOT_EMPTY). */
export function createSuggestedResultCenterPlan(companyId: string) {
    return apiRequest<ResultCenter[]>(`/api/companies/${companyId}/result-centers/suggested-plan`, { method: "POST" })
}

export interface ResultCenterSettingsState {
    companyId: string
    requireResultCenter: boolean
    version: number | null
}

export function getResultCenterSettingsState(companyId: string) {
    return apiRequest<ResultCenterSettingsState>(`/api/companies/${companyId}/result-centers/settings`)
}

/** `PUT …/result-centers/settings` (#609): exige centro nos lançamentos; versão otimista. */
export function updateResultCenterSettings(companyId: string, requireResultCenter: boolean, expectedVersion: number | null) {
    return apiRequest<ResultCenterSettingsState>(`/api/companies/${companyId}/result-centers/settings`, {
        method: "PUT",
        body: JSON.stringify({ requireResultCenter, expectedVersion }),
    })
}


export type ResultCenterImportStatus =
    | "READY"
    | "ALREADY_EXISTS"
    | "INVALID_ROW"
    | "DUPLICATE_CODE"
    | "PARENT_NOT_READY"

export interface ResultCenterImportRow {
    code: string
    name: string
    type: ResultCenterType
}

export interface ResultCenterImportPreviewRow {
    rowNumber: number
    code: string
    name: string
    status: ResultCenterImportStatus
}

export interface ResultCenterImportPreview {
    ready: number
    alreadyExists: number
    invalid: number
    rows: ResultCenterImportPreviewRow[]
}

export function previewResultCenterImport(
    companyId: string,
    rows: ResultCenterImportRow[],
) {
    return apiRequest<ResultCenterImportPreview>(
        `/api/companies/${companyId}/result-centers/import/preview`,
        {
            method: "POST",
            body: JSON.stringify({ rows }),
        },
    )
}

export function applyResultCenterImport(
    companyId: string,
    rows: ResultCenterImportRow[],
) {
    return apiRequest<{ created: number; alreadyExists: number }>(
        `/api/companies/${companyId}/result-centers/import/apply`,
        {
            method: "POST",
            body: JSON.stringify({ rows }),
        },
    )
}
