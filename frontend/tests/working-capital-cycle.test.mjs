import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { getWorkingCapitalCycle, getWorkingCapitalCycleEvolution } from "../src/features/reports/api/reports-api.ts"
import { shiftYearMonth } from "../src/features/reports/lib/working-capital-evolution.ts"
import {
  findNavigationByPath,
  navigationModules,
} from "../src/components/layout/navigation.ts"

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

test("Ciclo financeiro is published with existing financial permissions", () => {
  const router = readFileSync(
    new URL("../src/app/router/app-router.tsx", import.meta.url),
    "utf8",
  )
  const page = readFileSync(
    new URL("../src/features/reports/pages/working-capital-cycle-page.tsx", import.meta.url),
    "utf8",
  )

  const item = findNavigationByPath(
    navigationModules,
    "/reports/working-capital-cycle",
  ).item

  assert.equal(item.id, "ciclo")
  assert.deepEqual(item.permissions, [
    "FINANCIAL_ENTRY_VIEW",
    "FINANCIAL_ENTRY_MANAGE",
  ])
  assert.match(
    router,
    /path="\/reports\/working-capital-cycle"[\s\S]*?<WorkingCapitalCyclePage/,
  )
  assert.match(page, /getWorkingCapitalCycle/)
  assert.match(page, /receivablesGrantedDays/)
  assert.match(page, /receivablesRealDays/)
  assert.match(page, /payablesGrantedDays/)
  assert.match(page, /payablesRealDays/)
  assert.match(page, /dailyPurchases/)
  assert.match(page, /receivablesAnalytics\.overduePercent/)
  assert.match(page, /receivablesAnalytics\.onTimePercent/)
  assert.match(page, /receivableBands/)
  assert.match(page, /receivablePartners/)
  assert.match(page, /getWorkingCapitalCycleEvolution/)
  assert.match(page, /Evolução dos últimos 12 meses/)
  assert.match(page, /receivablesOpenAmount/)
  assert.match(page, /payablesOverdueAmount/)
  assert.doesNotMatch(page, /receivablesDays\s*[+\-*/]|payablesDays\s*[+\-*/]/)
  assert.doesNotMatch(page, /overdueAmount\s*\/|onTimePercent\s*[*/]/)
  assert.doesNotMatch(page, /Number\(.*receivables|parseFloat/)
})

test("cycle API sends PME only when explicitly informed", async () => {
  const calls = []
  globalThis.fetch = async (path, options) => {
    calls.push({ path, options })
    return Response.json({
      from: "2026-11-01",
      to: "2026-11-30",
      periodDays: 30,
      receivableTitles: 0,
      payableTitles: 0,
      receivedTitles: 0,
      paidTitles: 0,
      receivablesGrantedDays: null,
      receivablesRealDays: null,
      payablesGrantedDays: null,
      payablesRealDays: null,
      receivablesDays: null,
      payablesDays: null,
      inventoryDays: null,
      inventoryDaysSource: "NONE",
      operatingCycleDays: null,
      financialCycleDays: null,
      dailyRevenue: "0.00",
      dailyPurchases: "0.00",
      cycleWorkingCapital: null,
      receivablesAnalytics: {
        averageDelayDays: null,
        onTimePercent: null,
        interestAmount: "0.00",
        discountAmount: "0.00",
        sightAmount: "0.00",
        anticipatedTitles: 0,
        anticipatedAmount: "0.00",
        anticipatedAverageDays: null,
        openAmount: "0.00",
        overdueAmount: "0.00",
        overduePercent: null,
        openDelayDays: null,
        balanceTermDays: null,
      },
      payablesAnalytics: {
        averageDelayDays: null,
        onTimePercent: null,
        interestAmount: "0.00",
        discountAmount: "0.00",
        sightAmount: "0.00",
        anticipatedTitles: 0,
        anticipatedAmount: "0.00",
        anticipatedAverageDays: null,
        openAmount: "0.00",
        overdueAmount: "0.00",
        overduePercent: null,
        openDelayDays: null,
        balanceTermDays: null,
      },
      receivableBands: [],
      payableBands: [],
      receivablePartners: [],
      payablePartners: [],
    })
  }

  await getWorkingCapitalCycle("company-1", "2026-11-01", "2026-11-30")
  await getWorkingCapitalCycle("company-1", "2026-11-01", "2026-11-30", "7,50")

  assert.equal(
    calls[0].path,
    "/api/companies/company-1/financial-reports/working-capital-cycle?from=2026-11-01&to=2026-11-30",
  )
  assert.equal(
    calls[1].path,
    "/api/companies/company-1/financial-reports/working-capital-cycle?from=2026-11-01&to=2026-11-30&inventoryDays=7.50",
  )
})


test("cycle evolution month window handles year rollover without financial parsing", () => {
  assert.equal(shiftYearMonth("2026-01", -11), "2025-02")
  assert.equal(shiftYearMonth("2026-12", -11), "2026-01")
  assert.equal(shiftYearMonth("2026-01", 1), "2026-02")
})

test("cycle evolution API sends 12-month window and normalizes PME", async () => {
  const calls = []
  globalThis.fetch = async (path, options) => {
    calls.push({ path: String(path), options })
    return Response.json({
      fromMonth: "2025-12",
      toMonth: "2026-11",
      points: [],
    })
  }

  await getWorkingCapitalCycleEvolution(
    "company-1",
    "2025-12",
    "2026-11",
    "7,50",
  )

  assert.equal(
    calls[0].path,
    "/api/companies/company-1/financial-reports/working-capital-cycle/evolution?fromMonth=2025-12&toMonth=2026-11&inventoryDays=7.50",
  )
  assert.equal(calls[0].options.cache, "no-store")
})

test("cycle evolution UI only formats backend values", () => {
  const page = readFileSync(
    new URL("../src/features/reports/pages/working-capital-cycle-page.tsx", import.meta.url),
    "utf8",
  )

  assert.match(page, /formatDays\(row\.receivablesDays\)/)
  assert.match(page, /formatDays\(row\.financialCycleDays\)/)
  assert.match(page, /formatExactCurrency\(row\.receivablesOpenAmount\)/)
  assert.match(page, /formatExactCurrency\(row\.payablesOverdueAmount\)/)
  assert.doesNotMatch(page, /Number\(row\.|parseFloat\(row\.|parseInt\(row\./)
})
