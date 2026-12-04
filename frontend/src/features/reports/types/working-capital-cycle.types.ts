export type InventoryDaysSource = "REQUEST" | "SETTINGS" | "NONE"

export interface CycleSideAnalytics {
    averageDelayDays: string | null
    onTimePercent: string | null
    interestAmount: string
    discountAmount: string
    sightAmount: string
    anticipatedTitles: number
    anticipatedAmount: string
    anticipatedAverageDays: string | null
    openAmount: string
    overdueAmount: string
    overduePercent: string | null
    openDelayDays: string | null
    balanceTermDays: string | null
}

export interface CycleBand {
    label: string
    titles: number
    amount: string
}

export interface CyclePartner {
    partnerId: string | null
    partnerName: string | null
    volume: string
    grantedDays: string | null
    realDays: string | null
    averageDelayDays: string | null
    overdueOpen: string
}

export interface WorkingCapitalCycleReport {
    from: string
    to: string
    periodDays: number
    receivableTitles: number
    payableTitles: number
    receivedTitles: number
    paidTitles: number
    receivablesGrantedDays: string | null
    receivablesRealDays: string | null
    payablesGrantedDays: string | null
    payablesRealDays: string | null
    receivablesDays: string | null
    payablesDays: string | null
    inventoryDays: string | null
    /** Origem do PME usado: parâmetro da consulta, configuração da empresa ou nenhum. */
    inventoryDaysSource: InventoryDaysSource
    operatingCycleDays: string | null
    financialCycleDays: string | null
    dailyRevenue: string
    dailyPurchases: string
    cycleWorkingCapital: string | null
    receivablesAnalytics: CycleSideAnalytics
    payablesAnalytics: CycleSideAnalytics
    receivableBands: CycleBand[]
    payableBands: CycleBand[]
    receivablePartners: CyclePartner[]
    payablePartners: CyclePartner[]
}

/** #697 — configuração da empresa (PME e estoque informado). Nulo = não configurado. */
export interface WorkingCapitalSettings {
    companyId: string
    inventoryDays: number | null
    informedInventoryAmount: string | null
    version: number | null
}

export interface WorkingCapitalSettingsUpdate {
    inventoryDays: number | null
    informedInventoryAmount: string | null
    expectedVersion: number | null
}


export interface WorkingCapitalCycleEvolutionPoint {
    month: string
    asOf: string
    receivablesDays: string | null
    payablesDays: string | null
    inventoryDays: string | null
    operatingCycleDays: string | null
    financialCycleDays: string | null
    receivablesOpenAmount: string
    receivablesOverdueAmount: string
    payablesOpenAmount: string
    payablesOverdueAmount: string
    inventoryDaysSource: InventoryDaysSource
}

export interface WorkingCapitalCycleEvolutionReport {
    fromMonth: string
    toMonth: string
    points: WorkingCapitalCycleEvolutionPoint[]
}
