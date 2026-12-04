import { apiRequest } from "../../../lib/api/api-client.ts"
import type { FinancialIndicatorsReport } from "../types/financial-indicators.types.ts"

export async function getFinancialIndicators(
    companyId: string,
    year: number,
    throughMonth: number,
): Promise<FinancialIndicatorsReport> {
    const params = new URLSearchParams({
        year: String(year),
        throughMonth: String(throughMonth),
    })

    return apiRequest<FinancialIndicatorsReport>(
        `/api/companies/${encodeURIComponent(companyId)}/financial-reports/financial-indicators?${params}`,
        { cache: "no-store" },
    )
}
