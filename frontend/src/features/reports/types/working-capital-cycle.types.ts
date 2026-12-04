export type InventoryDaysSource = "REQUEST" | "SETTINGS" | "NONE"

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
