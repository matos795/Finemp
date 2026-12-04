import { apiRequest } from "../../../lib/api/api-client.ts"
import type { ManagerialBalanceSheetReport } from "../types/managerial-balance-sheet.types.ts"

export async function getManagerialBalanceSheet(
    companyId: string,
    asOf: string,
): Promise<ManagerialBalanceSheetReport> {
    const params = new URLSearchParams({ asOf })

    return apiRequest<ManagerialBalanceSheetReport>(
        `/api/companies/${encodeURIComponent(companyId)}/financial-reports/managerial-balance-sheet?${params}`,
        { cache: "no-store" },
    )
}
