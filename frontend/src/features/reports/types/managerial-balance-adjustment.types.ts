export type ManagerialBalanceAdjustmentGroup =
    | "OUTROS_CREDITOS"
    | "BENS_DIREITOS"
    | "OUTRAS_OBRIGACOES_CP"
    | "OUTRAS_OBRIGACOES_LP"

export interface ManagerialBalanceAdjustment {
    id: string
    description: string
    group: ManagerialBalanceAdjustmentGroup
    amount: string
    validFrom: string
    validUntil: string | null
    active: boolean
    version: number
}

export interface ManagerialBalanceAdjustmentValues {
    description: string
    group: ManagerialBalanceAdjustmentGroup
    amount: string
    validFrom: string
    validUntil: string | null
}

export interface ManagerialBalanceAdjustmentFilter {
    group: ManagerialBalanceAdjustmentGroup | ""
    status: "" | "active" | "inactive"
}
