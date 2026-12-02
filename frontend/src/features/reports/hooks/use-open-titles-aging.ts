import {
    keepPreviousData,
    useQuery,
} from "@tanstack/react-query"
import { getOpenTitlesAging } from "../api/reports-api"
import type {
    AgingDirection,
    AgingScope,
} from "../types/aging.types"

export function useOpenTitlesAging(
    companyId: string | undefined,
    direction: AgingDirection,
    asOf: string,
    scope: AgingScope,
    resultCenterId?: string,
) {
    return useQuery({
        queryKey: [
            "companies",
            companyId,
            "financial-reports",
            "aging",
            { direction, asOf, scope, resultCenterId },
        ],
        queryFn: () =>
            getOpenTitlesAging(companyId!, direction, asOf, scope, resultCenterId),
        enabled: Boolean(companyId && asOf),
        placeholderData: (previousData, previousQuery) =>
            previousQuery?.queryKey[1] === companyId
                ? keepPreviousData(previousData)
                : undefined,
    })
}
