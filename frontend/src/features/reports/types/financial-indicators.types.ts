export interface FinancialIndicatorsReport {
    year: number
    throughMonth: number
    asOf: string
    partial: boolean
    coverage: string[]
    currentLiquidity: string | null
    immediateLiquidity: string | null
    roaPercent: string | null
    roePercent: string | null
    currentAssets: string
    currentLiabilities: string
    cashAndBanks: string
    netResult: string
    totalAssets: string
    equity: string
}
