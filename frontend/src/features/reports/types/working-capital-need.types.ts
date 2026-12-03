export type InventorySource = "INFORMED" | "ESTIMATED" | "NONE"

export interface WorkingCapitalLever {
    days: number
    receivables: string
    payables: string
    inventory: string | null
}

/** Resposta de `GET …/financial-reports/working-capital` (#732). Valores monetários como string exata. */
export interface WorkingCapitalReport {
    asOf: string
    baseMonths: number
    windowFrom: string
    cash: string
    receivables: string
    overdueReceivables: string
    inventory: string
    inventorySource: InventorySource
    operatingAssets: string
    suppliers: string
    payroll: string
    taxes: string
    otherOperating: string
    operatingLiabilities: string
    workingCapitalNeed: string
    shortTermFinancing: string
    longTermFinancing: string
    treasuryBalance: string | null
    permanentWorkingCapital: string | null
    fleurietType: number | null
    unavailableReason: string | null
    dailySales: string
    dailyPurchases: string
    receivablesDays: string | null
    payablesDays: string | null
    inventoryDays: number | null
    financialCycleDays: string | null
    cycleWorkingCapital: string | null
    salesDays: string | null
    /** Percentual do faturamento anual, já ×100 com uma casa. */
    annualRevenuePercent: string | null
    levers: WorkingCapitalLever[]
}
