import { apiRequest } from "../../../lib/api/api-client.ts"

export type ImplementationSignalState = "AVAILABLE" | "NONE" | "NO_ACCESS"

export interface CompanyImplementationSignals {
    bankAccounts: ImplementationSignalState
    financialCategories: ImplementationSignalState
    resultCenters: ImplementationSignalState
    inventoryProducts: ImplementationSignalState
    assets: ImplementationSignalState
}

export function getCompanyImplementationSignals(companyId: string) {
    return apiRequest<CompanyImplementationSignals>(
        `/api/companies/${companyId}/implementation/signals`,
    )
}
