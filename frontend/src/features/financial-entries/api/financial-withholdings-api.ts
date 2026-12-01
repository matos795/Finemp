import { apiRequest } from "../../../lib/api/api-client"
import type {
    FinancialWithholding,
    FinancialWithholdingHistoryPage,
    FinancialWithholdingPage,
    FinancialWithholdingReceipt,
    FinancialWithholdingValues,
    WithholdingTreatment,
} from "../types/financial-withholding.types"

function path(companyId: string, entryId: string) {
    return `/api/companies/${encodeURIComponent(companyId)}/financial-entries/${encodeURIComponent(entryId)}/withholdings`
}

export function listFinancialWithholdings(
    companyId: string,
    entryId: string,
    page: number,
    treatment?: WithholdingTreatment | "",
): Promise<FinancialWithholdingPage> {
    const params = new URLSearchParams({
        page: String(page),
        size: "20",
    })
    if (treatment) params.set("treatment", treatment)

    return apiRequest<FinancialWithholdingPage>(
        `${path(companyId, entryId)}?${params}`,
        { cache: "no-store" },
    )
}

export function createFinancialWithholding(
    companyId: string,
    entryId: string,
    entryVersion: number,
    values: FinancialWithholdingValues,
    idempotencyKey: string,
): Promise<FinancialWithholdingReceipt> {
    return apiRequest<FinancialWithholdingReceipt>(
        path(companyId, entryId),
        {
            method: "POST",
            headers: { "Idempotency-Key": idempotencyKey },
            body: JSON.stringify({ entryVersion, values }),
        },
    )
}

export function updateFinancialWithholding(
    companyId: string,
    entryId: string,
    entryVersion: number,
    withholdingId: string,
    expectedVersion: number,
    values: FinancialWithholdingValues,
    idempotencyKey: string,
): Promise<FinancialWithholdingReceipt> {
    return apiRequest<FinancialWithholdingReceipt>(
        `${path(companyId, entryId)}/${encodeURIComponent(withholdingId)}`,
        {
            method: "PUT",
            headers: { "Idempotency-Key": idempotencyKey },
            body: JSON.stringify({ entryVersion, expectedVersion, values }),
        },
    )
}

export function deleteFinancialWithholding(
    companyId: string,
    entryId: string,
    entryVersion: number,
    withholdingId: string,
    expectedVersion: number,
    idempotencyKey: string,
): Promise<FinancialWithholdingReceipt> {
    return apiRequest<FinancialWithholdingReceipt>(
        `${path(companyId, entryId)}/${encodeURIComponent(withholdingId)}/deletions`,
        {
            method: "POST",
            headers: { "Idempotency-Key": idempotencyKey },
            body: JSON.stringify({ entryVersion, expectedVersion }),
        },
    )
}

export function getFinancialWithholding(
    companyId: string,
    entryId: string,
    withholdingId: string,
): Promise<FinancialWithholding> {
    return apiRequest<FinancialWithholding>(
        `${path(companyId, entryId)}/${encodeURIComponent(withholdingId)}`,
        { cache: "no-store" },
    )
}

export function listFinancialWithholdingHistory(
    companyId: string,
    entryId: string,
    withholdingId: string,
    page: number,
): Promise<FinancialWithholdingHistoryPage> {
    const params = new URLSearchParams({
        page: String(page),
        size: "20",
    })
    return apiRequest<FinancialWithholdingHistoryPage>(
        `${path(companyId, entryId)}/${encodeURIComponent(withholdingId)}/history?${params}`,
        { cache: "no-store" },
    )
}
