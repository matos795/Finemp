import type { PageResponse } from "../../../lib/api/pagination.types"

export type WithholdingTreatment = "PAYABLE" | "RECOVERABLE"

export interface FinancialWithholdingValues {
    taxCode: string
    treatment: WithholdingTreatment
    amount: string
    documentReference: string
}

export interface FinancialWithholding {
    id: string
    companyId: string
    entryId: string
    values: FinancialWithholdingValues
    version: number
    createdBy: string
    updatedBy: string
    createdAt: string
    updatedAt: string
}

export type FinancialWithholdingPage = PageResponse<FinancialWithholding>

export interface FinancialWithholdingReceipt {
    companyId: string
    commandId: string
    entryId: string
    withholdingId: string
    action: "CREATED" | "UPDATED" | "DELETED"
    version: number
    auditEventId: string
}

export interface FinancialWithholdingHistory {
    id: string
    action: string
    actorId: string
    occurredAt: string
    beforeState: Record<string, unknown> | null
    afterState: Record<string, unknown> | null
    commandId: string
}

export type FinancialWithholdingHistoryPage =
    PageResponse<FinancialWithholdingHistory>
