import { apiRequest } from "../../../lib/api/api-client"
import type {
    ManagerialBalanceAdjustment,
    ManagerialBalanceAdjustmentInput,
} from "../types/managerial-balance.types"

function path(companyId: string) {
    return `/api/companies/${encodeURIComponent(companyId)}/managerial-balance/adjustments`
}

export function listManagerialBalanceAdjustments(companyId: string) {
    return apiRequest<ManagerialBalanceAdjustment[]>(path(companyId), {
        cache: "no-store",
    })
}

export function createManagerialBalanceAdjustment(
    companyId: string,
    input: ManagerialBalanceAdjustmentInput,
) {
    return apiRequest<ManagerialBalanceAdjustment>(path(companyId), {
        method: "POST",
        body: JSON.stringify(input),
    })
}

export function updateManagerialBalanceAdjustment(
    companyId: string,
    adjustmentId: string,
    input: ManagerialBalanceAdjustmentInput,
) {
    return apiRequest<ManagerialBalanceAdjustment>(
        `${path(companyId)}/${encodeURIComponent(adjustmentId)}`,
        {
            method: "PUT",
            body: JSON.stringify(input),
        },
    )
}

export function deactivateManagerialBalanceAdjustment(
    companyId: string,
    adjustmentId: string,
    expectedVersion: number,
) {
    return apiRequest<ManagerialBalanceAdjustment>(
        `${path(companyId)}/${encodeURIComponent(adjustmentId)}/deactivate?expectedVersion=${expectedVersion}`,
        { method: "POST" },
    )
}
