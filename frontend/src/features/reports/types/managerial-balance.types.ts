export type ManagerialBalanceAdjustmentGroup =
    | "OTHER_CURRENT_ASSETS"
    | "OTHER_NON_CURRENT_ASSETS"
    | "OTHER_CURRENT_LIABILITIES"
    | "OTHER_NON_CURRENT_LIABILITIES"

export interface ManagerialBalanceAdjustment {
    id: string
    group: ManagerialBalanceAdjustmentGroup
    description: string
    amount: string
    validFrom: string
    validUntil: string | null
    active: boolean
    version: number
}

export interface ManagerialBalanceAdjustmentInput {
    group: ManagerialBalanceAdjustmentGroup
    description: string
    amount: string
    validFrom: string
    validUntil: string | null
    expectedVersion: number | null
}
