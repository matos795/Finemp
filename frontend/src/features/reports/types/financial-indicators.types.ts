export interface FinancialIndicatorsReport {
    year: number
    throughMonth: number
    asOf: string
    partial: boolean
    coverage: string[]
    currentLiquidity: string | null
    immediateLiquidity: string | null
    generalLiquidity: string | null
    quickLiquidity: string | null
    debtPercent: string | null
    longTermDebtToEquityPercent: string | null
    workingCapital: string
    debtCompositionPercent: string | null
    fixedAssetToEquityPercent: string | null
    roaPercent: string | null
    roePercent: string | null
    currentAssets: string
    currentLiabilities: string
    cashAndBanks: string
    inventoryValue: string
    nonCurrentAssets: string
    nonCurrentLiabilities: string
    totalLiabilities: string
    netResult: string
    totalAssets: string
    equity: string
}
