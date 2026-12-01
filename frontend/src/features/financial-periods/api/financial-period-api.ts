import { apiRequest } from "../../../lib/api/api-client.ts"
import { emptyPeriodFilters, type PeriodFilters } from "../lib/period-filters.ts"

export interface FinancialPeriodState {
    id: string | null
    companyId: string
    period: string
    closed: boolean
    version: number | null
    updatedBy: string | null
    updatedAt: string | null
}

export interface FinancialPeriodHistory {
    id: string
    action: string
    actorId: string
    occurredAt: string
    beforeState: unknown
    afterState: unknown
    reason: string | null
    commandId: string
}

export interface PagedResponse<T> {
    items: T[]
    page: number
    size: number
    totalItems: number
    totalPages: number
}

export interface FinancialPeriodReceipt {
    companyId: string
    commandId: string
    periodId: string
    period: string
    closed: boolean
    version: number
    auditEventId: string
}

export function listFinancialPeriods(
    companyId: string,
    page = 0,
    size = 20,
    filters: PeriodFilters = emptyPeriodFilters,
) {
    const params = new URLSearchParams({ page: String(page), size: String(size) })
    if (filters.from) params.set("from", filters.from)
    if (filters.to) params.set("to", filters.to)
    if (filters.status !== "all") params.set("closed", String(filters.status === "closed"))

    return apiRequest<PagedResponse<FinancialPeriodState>>(
        `/api/companies/${companyId}/financial-periods?${params}`,
    )
}

export function getFinancialPeriod(
    companyId: string,
    period: string,
) {
    return apiRequest<FinancialPeriodState>(
        `/api/companies/${companyId}/financial-periods/${period}`,
    )
}

export function listFinancialPeriodHistory(
    companyId: string,
    period: string,
    page = 0,
    size = 20,
) {
    return apiRequest<PagedResponse<FinancialPeriodHistory>>(
        `/api/companies/${companyId}/financial-periods/${period}/history?page=${page}&size=${size}`,
    )
}

export function closeFinancialPeriod(
    companyId: string,
    period: string,
    expectedVersion: number | null,
    commandId = crypto.randomUUID(),
) {
    return apiRequest<FinancialPeriodReceipt>(
        `/api/companies/${companyId}/financial-periods/${period}/closures`,
        {
            method: "POST",
            headers: {
                "Idempotency-Key": commandId,
            },
            body: JSON.stringify({ expectedVersion }),
        },
    )
}

export function reopenFinancialPeriod(
    companyId: string,
    period: string,
    expectedVersion: number,
    reason: string,
    commandId = crypto.randomUUID(),
) {
    return apiRequest<FinancialPeriodReceipt>(
        `/api/companies/${companyId}/financial-periods/${period}/reopenings`,
        {
            method: "POST",
            headers: {
                "Idempotency-Key": commandId,
            },
            body: JSON.stringify({
                expectedVersion,
                reason: reason.trim(),
            }),
        },
    )
}
