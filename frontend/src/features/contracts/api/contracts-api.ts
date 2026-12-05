import { apiRequest } from "../../../lib/api/api-client.ts"
import type {
    Contract,
    ContractAdjustment,
    ContractAdjustmentRequest,
    ContractFilter,
    ContractPage,
    ContractPartnerOptionPage,
    ContractValues,
    BillingGeneration,
    BillingOccurrenceReport,
    BillingOccurrenceFinancialEntryResult,
} from "../types/contract.types.ts"

export const CONTRACTS_PAGE_SIZE = 50

function contractsPath(companyId: string) {
    return `/api/companies/${encodeURIComponent(companyId)}/contracts`
}

export function listContracts(
    companyId: string,
    filter: ContractFilter,
    page: number,
    signal?: AbortSignal,
): Promise<ContractPage> {
    const params = new URLSearchParams({
        page: String(page),
        size: String(CONTRACTS_PAGE_SIZE),
    })

    const search = filter.search.trim()
    if (search) params.set("search", search)
    if (filter.active) params.set("active", filter.active)

    return apiRequest<ContractPage>(
        `${contractsPath(companyId)}?${params}`,
        { signal },
    )
}

export function listContractPartnerOptions(
    companyId: string,
    search: string,
    signal?: AbortSignal,
): Promise<ContractPartnerOptionPage> {
    const params = new URLSearchParams({
        page: "0",
        size: String(CONTRACTS_PAGE_SIZE),
    })

    const text = search.trim()
    if (text) params.set("search", text)

    return apiRequest<ContractPartnerOptionPage>(
        `${contractsPath(companyId)}/partners?${params}`,
        { signal },
    )
}

export function createContract(
    companyId: string,
    values: ContractValues,
): Promise<Contract> {
    return apiRequest<Contract>(contractsPath(companyId), {
        method: "POST",
        body: JSON.stringify({
            ...values,
            expectedVersion: null,
        }),
    })
}

export function updateContract(
    companyId: string,
    contract: Contract,
    values: ContractValues,
): Promise<Contract> {
    return apiRequest<Contract>(
        `${contractsPath(companyId)}/${encodeURIComponent(contract.id)}`,
        {
            method: "PUT",
            body: JSON.stringify({
                ...values,
                expectedVersion: contract.version,
            }),
        },
    )
}


export function closeContract(
    companyId: string,
    contract: Contract,
    closureDate: string,
): Promise<Contract> {
    return apiRequest<Contract>(
        `${contractsPath(companyId)}/${encodeURIComponent(contract.id)}/closure`,
        {
            method: "POST",
            body: JSON.stringify({
                closureDate,
                expectedVersion: contract.version,
            }),
        },
    )
}

export function deleteContract(
    companyId: string,
    contract: Contract,
): Promise<void> {
    return apiRequest<void>(
        `${contractsPath(companyId)}/${encodeURIComponent(contract.id)}?expectedVersion=${contract.version}`,
        { method: "DELETE" },
    )
}


export function listContractAdjustments(
    companyId: string,
    contractId: string,
    signal?: AbortSignal,
): Promise<ContractAdjustment[]> {
    return apiRequest<ContractAdjustment[]>(
        `${contractsPath(companyId)}/${encodeURIComponent(contractId)}/adjustments`,
        { signal },
    )
}

export function applyContractAdjustment(
    companyId: string,
    contractId: string,
    request: ContractAdjustmentRequest,
): Promise<ContractAdjustment> {
    return apiRequest<ContractAdjustment>(
        `${contractsPath(companyId)}/${encodeURIComponent(contractId)}/adjustments`,
        { method: "POST", body: JSON.stringify(request) },
    )
}

export function getBillingOccurrences(
    companyId: string,
    competence: string,
    page: number,
    signal?: AbortSignal,
): Promise<BillingOccurrenceReport> {
    const params = new URLSearchParams({
        competence,
        page: String(page),
        size: String(CONTRACTS_PAGE_SIZE),
    })

    return apiRequest<BillingOccurrenceReport>(
        `${contractsPath(companyId)}/billing-occurrences?${params}`,
        { signal, cache: "no-store" },
    )
}

/** Gera, sem duplicar, as ocorrências de cobrança pendentes até a competência alvo. */
export function generateBillingOccurrences(
    companyId: string,
    targetCompetence: string,
): Promise<BillingGeneration> {
    return apiRequest<BillingGeneration>(
        `${contractsPath(companyId)}/billing-occurrences/generations`,
        {
            method: "POST",
            body: JSON.stringify({ targetCompetence }),
        },
    )
}


export function createBillingOccurrenceFinancialEntry(
    companyId: string,
    occurrenceId: string,
    values: {
        documentDate: string
        entryDate: string
        bankAccountId: string
        categoryId: string
        resultCenterId: string | null
        paymentMethod: string | null
        documentNumber: string | null
        notes: string | null
    },
): Promise<BillingOccurrenceFinancialEntryResult> {
    return apiRequest<BillingOccurrenceFinancialEntryResult>(
        `${contractsPath(companyId)}/billing-occurrences/${encodeURIComponent(occurrenceId)}/financial-entry`,
        {
            method: "POST",
            headers: { "Idempotency-Key": crypto.randomUUID() },
            body: JSON.stringify(values),
        },
    )
}
