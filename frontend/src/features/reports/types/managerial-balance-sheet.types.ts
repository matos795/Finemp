import type { ManagerialBalanceAdjustmentGroup } from "./managerial-balance-adjustment.types.ts"

export type ManagerialBalanceSource =
    | "BANK_ACCOUNTS"
    | "RECEIVABLES"
    | "PAYABLES"
    | "MANUAL_ADJUSTMENTS"
    | "ASSETS"
    | "DEBTS"
    | "INVENTORY"

export interface ManagerialBalancePartialSource {
    source: ManagerialBalanceSource
    coverage: string[]
    reason: string
    unresolvedItems: number
}

export interface ManagerialBalanceMissingSource {
    source: ManagerialBalanceSource
    reason: string
}

export interface ManagerialBalanceManualAdjustment {
    id: string
    description: string
    group: ManagerialBalanceAdjustmentGroup
    amount: string
    validFrom: string
    validUntil: string | null
}

export interface ManagerialBalanceSheetReport {
    asOf: string
    partial: boolean
    coveredSources: ManagerialBalanceSource[]
    partialSources: ManagerialBalancePartialSource[]
    unavailableSources: ManagerialBalanceMissingSource[]
    cashAndBanks: string
    receivables: string
    receivableCount: number
    inventoryValue: string
    inventoryValuedProducts: number
    inventoryUnvaluedProducts: number
    otherCurrentAssets: string
    currentAssets: string
    assetBookValue: string
    assetCount: number
    otherNonCurrentAssets: string
    nonCurrentAssets: string
    totalAssets: string
    payables: string
    payableCount: number
    debtCurrentLiabilities: string
    debtCurrentInstallments: number
    otherCurrentLiabilities: string
    currentLiabilities: string
    debtNonCurrentLiabilities: string
    debtNonCurrentInstallments: number
    otherNonCurrentLiabilities: string
    nonCurrentLiabilities: string
    totalLiabilities: string
    equity: string
    manualAdjustments: ManagerialBalanceManualAdjustment[]
}
