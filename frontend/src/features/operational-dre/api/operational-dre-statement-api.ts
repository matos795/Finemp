import { apiRequest } from "../../../lib/api/api-client.ts"
import type { DreStatementQuery, OperationalDreStatement } from "../types/dre-statement.types.ts"

/** `GET …/financial-reports/operational-dre/statement` (#666). */
export function getOperationalDreStatement(
    companyId: string,
    query: DreStatementQuery,
): Promise<OperationalDreStatement> {
    const params = new URLSearchParams({
        year: String(query.year),
        fromMonth: String(query.fromMonth),
        toMonth: String(query.toMonth),
        view: query.view,
    })

    if (query.resultCenterId) {
        params.set("resultCenterId", query.resultCenterId)
    }

    return apiRequest<OperationalDreStatement>(
        `/api/companies/${encodeURIComponent(companyId)}/financial-reports/operational-dre/statement?${params}`,
        { cache: "no-store" },
    )
}
