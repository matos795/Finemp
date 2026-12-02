import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { getOperationalDreStatement } from "../api/operational-dre-statement-api"
import type { DreStatementQuery } from "../types/dre-statement.types"

/** DRE do período pronta para exibir (#666). */
export function useOperationalDreStatement(
    companyId: string | undefined,
    query: DreStatementQuery,
) {
    return useQuery({
        queryKey: ["companies", companyId, "financial-reports", "operational-dre-statement", query] as const,
        queryFn: () => getOperationalDreStatement(companyId!, query),
        enabled: Boolean(companyId),
        placeholderData: (previousData, previousQuery) =>
            previousQuery?.queryKey[1] === companyId
                ? keepPreviousData(previousData)
                : undefined,
    })
}
