import { apiRequest } from "../../../lib/api/api-client.ts"
import type {
    ManagerialBalanceAdjustment,
    ManagerialBalanceAdjustmentValues,
} from "../types/managerial-balance-adjustment.types.ts"

function path(companyId: string) {
    return `/api/companies/${encodeURIComponent(companyId)}/managerial-balance/adjustments`
}

export async function listManagerialBalanceAdjustments(
    companyId: string,
    active?: boolean,
): Promise<ManagerialBalanceAdjustment[]> {
    const params = new URLSearchParams()

    if (active !== undefined) {
        params.set("active", String(active))
    }

    const query = params.size ? `?${params}` : ""

    return apiRequest<ManagerialBalanceAdjustment[]>(
        `${path(companyId)}${query}`,
        { cache: "no-store" },
    )
}

export async function createManagerialBalanceAdjustment(
    companyId: string,
    values: ManagerialBalanceAdjustmentValues,
): Promise<ManagerialBalanceAdjustment> {
    return apiRequest<ManagerialBalanceAdjustment>(
        path(companyId),
        {
            method: "POST",
            body: JSON.stringify({
                ...values,
                expectedVersion: null,
            }),
        },
    )
}

export async function updateManagerialBalanceAdjustment(
    companyId: string,
    current: Pick<ManagerialBalanceAdjustment, "id" | "version">,
    values: ManagerialBalanceAdjustmentValues,
): Promise<ManagerialBalanceAdjustment> {
    return apiRequest<ManagerialBalanceAdjustment>(
        `${path(companyId)}/${encodeURIComponent(current.id)}`,
        {
            method: "PUT",
            body: JSON.stringify({
                ...values,
                expectedVersion: current.version,
            }),
        },
    )
}

export async function setManagerialBalanceAdjustmentActive(
    companyId: string,
    adjustment: Pick<ManagerialBalanceAdjustment, "id" | "version">,
    active: boolean,
): Promise<ManagerialBalanceAdjustment> {
    const action = active ? "activate" : "deactivate"
    const params = new URLSearchParams({
        expectedVersion: String(adjustment.version),
    })

    return apiRequest<ManagerialBalanceAdjustment>(
        `${path(companyId)}/${encodeURIComponent(adjustment.id)}/${action}?${params}`,
        { method: "POST" },
    )
}
