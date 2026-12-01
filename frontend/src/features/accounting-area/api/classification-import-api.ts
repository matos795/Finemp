import { apiRequest } from "../../../lib/api/api-client"

export type GestaoClassificationImportStatus =
    | "READY"
    | "ALREADY_MATCHED"
    | "WOULD_RECLASSIFY"
    | "ACCOUNT_NOT_FOUND"
    | "INVALID_CLASSIFICATION"
    | "CONFLICTING_DUPLICATE"
    | "AMBIGUOUS_ACCOUNT_KEY"

export interface GestaoClassificationPreviewRow {
    sourceRow: number
    accountKey: string
    accountId: string | null
    accountDescription: string | null
    currentDreClassification: string | null
    currentDreOpenClassification: string | null
    currentEbitdaClassification: string | null
    targetDreClassification: string | null
    targetDreOpenClassification: string | null
    targetEbitdaClassification: string | null
    status: GestaoClassificationImportStatus
    newCatalogEntry: boolean
}

export interface GestaoClassificationPreview {
    profile: string
    accountingSourceId: string
    fileSha256: string
    previewFingerprint: string
    totalRows: number
    uniqueMappings: number
    duplicateRowsIgnored: number
    readyCount: number
    alreadyMatchedCount: number
    wouldReclassifyCount: number
    accountNotFoundCount: number
    invalidCount: number
    conflictingDuplicateCount: number
    ambiguousAccountCount: number
    newCatalogEntryCount: number
    blockingIssueCount: number
    rows: GestaoClassificationPreviewRow[]
    confirmable: boolean
}

export interface GestaoClassificationImportReceipt {
    accountingSourceId: string
    fileSha256: string
    classifiedCount: number
    reclassifiedCount: number
    skippedAlreadyMatchedCount: number
    skippedAccountNotFoundCount: number
    createdCatalogEntryCount: number
}

function importPath(companyId: string, action: "preview" | "confirm") {
    return `/api/companies/${encodeURIComponent(companyId)}/accounting-classification-import/${action}`
}

export async function previewGestaoClassification(
    companyId: string,
    accountingSourceId: string,
    file: File,
): Promise<GestaoClassificationPreview> {
    const form = new FormData()
    form.append("accountingSourceId", accountingSourceId)
    form.append("file", file)

    return apiRequest<GestaoClassificationPreview>(
        importPath(companyId, "preview"),
        { method: "POST", body: form },
    )
}

export async function confirmGestaoClassification(
    companyId: string,
    accountingSourceId: string,
    file: File,
    preview: GestaoClassificationPreview,
    allowReclassification: boolean,
): Promise<GestaoClassificationImportReceipt> {
    const form = new FormData()
    form.append("accountingSourceId", accountingSourceId)
    form.append("expectedFileSha256", preview.fileSha256)
    form.append("expectedPreviewFingerprint", preview.previewFingerprint)
    form.append("allowReclassification", String(allowReclassification))
    form.append("file", file)

    return apiRequest<GestaoClassificationImportReceipt>(
        importPath(companyId, "confirm"),
        { method: "POST", body: form },
    )
}
