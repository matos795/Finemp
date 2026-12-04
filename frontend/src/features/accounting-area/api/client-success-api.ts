import { apiRequest } from "../../../lib/api/api-client.ts"

export type ClientSuccessActionStatus = "OPEN" | "IN_PROGRESS" | "DONE" | "CANCELED"
export type ClosingDecisionStatus = "OPEN" | "DONE" | "CANCELED"

export interface ClosingDecision {
    id: string
    decisionOn: string
    objective: string
    responsible: string | null
    status: ClosingDecisionStatus
    startOn: string | null
    endOn: string | null
    notes: string | null
    decisionId: string | null
    decisionObjective: string | null
    version: number
    createdAt: string
    updatedAt: string
}

export interface ClientSuccessAction {
    id: string
    title: string
    description: string | null
    responsible: string
    status: ClientSuccessActionStatus
    startOn: string | null
    dueOn: string | null
    completedAt: string | null
    notes: string | null
    version: number
    createdAt: string
    updatedAt: string
}

export interface ClientSuccessResponsibleSummary {
    responsible: string
    open: number
    inProgress: number
    done: number
    canceled: number
    total: number
}

export interface ClientSuccessActionPage {
    items: ClientSuccessAction[]
    page: number
    size: number
    totalItems: number
    totalPages: number
}

function json(method: string, body: unknown): RequestInit {
    return { method, body: JSON.stringify(body) }
}

export function getClientSuccessResponsibleSummary(companyId: string) {
    return apiRequest<ClientSuccessResponsibleSummary[]>(
        `/api/companies/${companyId}/client-success/actions/summary`,
    )
}

export function listClientSuccessActions(
    companyId: string,
    input: {
        status: ClientSuccessActionStatus | ""
        responsible: string
        page: number
        size?: number
    },
) {
    const params = new URLSearchParams({
        responsible: input.responsible.trim(),
        page: String(input.page),
        size: String(input.size ?? 50),
    })
    if (input.status) params.set("status", input.status)

    return apiRequest<ClientSuccessActionPage>(
        `/api/companies/${companyId}/client-success/actions?${params.toString()}`,
    )
}

export function createClientSuccessAction(
    companyId: string,
    input: {
        title: string
        description: string | null
        responsible: string
        startOn: string | null
        dueOn: string | null
        notes: string | null
        decisionId: string | null
    },
) {
    return apiRequest<ClientSuccessAction>(
        `/api/companies/${companyId}/client-success/actions`,
        json("POST", input),
    )
}

export function updateClientSuccessAction(
    companyId: string,
    actionId: string,
    input: {
        title: string
        description: string | null
        responsible: string
        status: ClientSuccessActionStatus
        startOn: string | null
        dueOn: string | null
        notes: string | null
        decisionId: string | null
        expectedVersion: number
    },
) {
    return apiRequest<ClientSuccessAction>(
        `/api/companies/${companyId}/client-success/actions/${actionId}`,
        json("PUT", input),
    )
}

export function deleteClientSuccessAction(
    companyId: string,
    actionId: string,
    expectedVersion: number,
) {
    return apiRequest<void>(
        `/api/companies/${companyId}/client-success/actions/${actionId}?expectedVersion=${expectedVersion}`,
        { method: "DELETE" },
    )
}


export function listClosingDecisions(companyId: string) {
    return apiRequest<ClosingDecision[]>(
        `/api/companies/${companyId}/client-success/decisions`,
    )
}

export function createClosingDecision(
    companyId: string,
    input: {
        decisionOn: string
        objective: string
        responsible: string | null
        startOn: string | null
        endOn: string | null
        notes: string | null
    },
) {
    return apiRequest<ClosingDecision>(
        `/api/companies/${companyId}/client-success/decisions`,
        json("POST", input),
    )
}

export function updateClosingDecision(
    companyId: string,
    decisionId: string,
    input: {
        decisionOn: string
        objective: string
        responsible: string | null
        status: ClosingDecisionStatus
        startOn: string | null
        endOn: string | null
        notes: string | null
        expectedVersion: number
    },
) {
    return apiRequest<ClosingDecision>(
        `/api/companies/${companyId}/client-success/decisions/${decisionId}`,
        json("PUT", input),
    )
}

export function deleteClosingDecision(
    companyId: string,
    decisionId: string,
    expectedVersion: number,
) {
    return apiRequest<void>(
        `/api/companies/${companyId}/client-success/decisions/${decisionId}?expectedVersion=${expectedVersion}`,
        { method: "DELETE" },
    )
}
