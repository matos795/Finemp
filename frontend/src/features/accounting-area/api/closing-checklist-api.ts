import { apiRequest } from "../../../lib/api/api-client.ts"

export type ClosingChecklistStatus = "PENDING" | "DONE" | "NOT_APPLICABLE"

export interface ClosingChecklistItem {
    id: string
    competence: string
    title: string
    status: ClosingChecklistStatus
    responsible: string | null
    notes: string | null
    version: number
    createdAt: string
    updatedAt: string
}

function json(method: string, body: unknown): RequestInit {
    return {
        method,
        body: JSON.stringify(body),
    }
}

export function listClosingChecklist(
    companyId: string,
    competence: string,
) {
    const params = new URLSearchParams({ competence })
    return apiRequest<ClosingChecklistItem[]>(
        `/api/companies/${companyId}/closing-checklist?${params.toString()}`,
    )
}

export function createClosingChecklistItem(
    companyId: string,
    input: {
        competence: string
        title: string
        responsible: string | null
        notes: string | null
    },
) {
    return apiRequest<ClosingChecklistItem>(
        `/api/companies/${companyId}/closing-checklist`,
        json("POST", input),
    )
}

export function updateClosingChecklistItem(
    companyId: string,
    itemId: string,
    input: {
        title: string
        status: ClosingChecklistStatus
        responsible: string | null
        notes: string | null
        expectedVersion: number
    },
) {
    return apiRequest<ClosingChecklistItem>(
        `/api/companies/${companyId}/closing-checklist/${itemId}`,
        json("PUT", input),
    )
}

export function deleteClosingChecklistItem(
    companyId: string,
    itemId: string,
    expectedVersion: number,
) {
    return apiRequest<void>(
        `/api/companies/${companyId}/closing-checklist/${itemId}?expectedVersion=${expectedVersion}`,
        { method: "DELETE" },
    )
}
