import type { PageResponse } from "../../../lib/api/pagination.types.ts"

export type ContractDirection = "INCOME" | "EXPENSE"

/** Periodicidade homologada, em meses (#383). */
export type BillingPeriodMonths = 1 | 2 | 3 | 6 | 12

export interface Contract {
    id: string
    companyId: string
    businessPartnerId: string
    businessPartnerName: string
    direction: ContractDirection
    description: string
    startDate: string
    endDate: string | null
    billingDay: number
    monthlyAmount: string
    active: boolean
    billingPeriodMonths: BillingPeriodMonths
    dueNextMonth: boolean
    version: number
    createdAt: string
    updatedAt: string
}

export type ContractPage = PageResponse<Contract>

export interface ContractPartnerOption {
    id: string
    name: string
}

export type ContractPartnerOptionPage = PageResponse<ContractPartnerOption>

export interface ContractFilter {
    search: string
    active: "true" | "false" | ""
}

export interface ContractValues {
    businessPartnerId: string
    direction: ContractDirection
    description: string
    startDate: string
    endDate: string | null
    billingDay: number
    monthlyAmount: string
    active: boolean
    billingPeriodMonths: BillingPeriodMonths
    dueNextMonth: boolean
}

export const defaultContractFilter: ContractFilter = {
    search: "",
    active: "true",
}


export type BillingOccurrenceStatus = "GENERATED" | "PENDING"

export interface BillingOccurrenceLine {
    contractId: string
    occurrenceId: string | null
    businessPartnerId: string
    businessPartnerName: string
    direction: ContractDirection
    description: string
    billingPeriodMonths: BillingPeriodMonths
    dueDate: string
    amount: string
    status: BillingOccurrenceStatus
}

export interface BillingOccurrenceReport {
    competence: string
    generatedIncome: string
    generatedExpense: string
    pendingIncome: string
    pendingExpense: string
    pendingThroughCompetence: number
    pendingBeforeCompetence: number
    contracts: PageResponse<BillingOccurrenceLine>
}

export interface BillingGeneration {
    targetCompetence: string
    created: number
    createdBeforeTarget: number
}
