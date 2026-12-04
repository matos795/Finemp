import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { getManagerialBalanceSheet } from "../src/features/reports/api/managerial-balance-sheet-api.ts"
import {
  findNavigationByPath,
  navigationModules,
} from "../src/components/layout/navigation.ts"

const originalFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = originalFetch
})

test("Balanço patrimonial is published only with BALANCE_SHEET_VIEW", () => {
  const item = findNavigationByPath(
    navigationModules,
    "/reports/balance",
  ).item

  assert.equal(item.id, "bal")
  assert.deepEqual(item.permissions, ["BALANCE_SHEET_VIEW"])

  const router = readFileSync(
    new URL("../src/app/router/app-router.tsx", import.meta.url),
    "utf8",
  )

  assert.match(
    router,
    /path="\/reports\/balance"[\s\S]*?BALANCE_SHEET_VIEW[\s\S]*?<ManagerialBalanceSheetPage/,
  )
})

test("managerial balance API sends the explicit date-base and no-store", async () => {
  const calls = []

  globalThis.fetch = async (path, options = {}) => {
    calls.push({ path: String(path), options })
    return Response.json({
      asOf: "2026-06-30",
      partial: true,
      coveredSources: [],
      partialSources: [],
      unavailableSources: [],
      cashAndBanks: "0.00",
      receivables: "0.00",
      receivableCount: 0,
      inventoryValue: "0.00",
      inventoryValuedProducts: 0,
      inventoryUnvaluedProducts: 0,
      otherCurrentAssets: "0.00",
      currentAssets: "0.00",
      assetBookValue: "0.00",
      assetCount: 0,
      otherNonCurrentAssets: "0.00",
      nonCurrentAssets: "0.00",
      totalAssets: "0.00",
      payables: "0.00",
      payableCount: 0,
      debtCurrentLiabilities: "0.00",
      debtCurrentInstallments: 0,
      otherCurrentLiabilities: "0.00",
      currentLiabilities: "0.00",
      debtNonCurrentLiabilities: "0.00",
      debtNonCurrentInstallments: 0,
      otherNonCurrentLiabilities: "0.00",
      nonCurrentLiabilities: "0.00",
      totalLiabilities: "0.00",
      equity: "0.00",
      manualAdjustments: [],
    })
  }

  await getManagerialBalanceSheet("company-1", "2026-06-30")

  assert.equal(
    calls[0].path,
    "/api/companies/company-1/financial-reports/managerial-balance-sheet?asOf=2026-06-30",
  )
  assert.equal(calls[0].options.cache, "no-store")
})

test("balance page presents server totals and coverage without recomputing them", () => {
  const source = readFileSync(
    new URL(
      "../src/features/reports/pages/managerial-balance-sheet-page.tsx",
      import.meta.url,
    ),
    "utf8",
  )

  assert.match(source, /report\.totalAssets/)
  assert.match(source, /report\.assetBookValue/)
  assert.match(source, /report\.assetCount/)
  assert.match(source, /report\.otherNonCurrentAssets/)
  assert.match(source, /Bens cadastrados/)
  assert.match(source, /report\.totalLiabilities/)
  assert.match(source, /report\.debtCurrentLiabilities/)
  assert.match(source, /report\.debtCurrentInstallments/)
  assert.match(source, /report\.debtNonCurrentLiabilities/)
  assert.match(source, /report\.debtNonCurrentInstallments/)
  assert.match(source, /report\.otherNonCurrentLiabilities/)
  assert.match(source, /Dívidas — curto prazo/)
  assert.match(source, /Dívidas — longo prazo/)
  assert.match(source, /report\.equity/)
  assert.match(source, /report\.coveredSources/)
  assert.match(source, /report\.partialSources/)
  assert.match(source, /report\.unavailableSources/)
  assert.match(source, /report\.inventoryValue/)
  assert.match(source, /report\.inventoryValuedProducts/)
  assert.match(source, /report\.inventoryUnvaluedProducts/)
  assert.match(source, /Estoque valorizado/)
  assert.match(source, />Parcial</)
  assert.match(source, /Cobertura parcial/)
  assert.match(source, /Complementos patrimoniais/)
  assert.doesNotMatch(source, /\.reduce\(/)
  assert.doesNotMatch(source, /parseFloat\(|parseInt\(|Number\(/)
})

test("unavailable sources are described instead of rendered as synthetic zero totals", () => {
  const source = readFileSync(
    new URL(
      "../src/features/reports/pages/managerial-balance-sheet-page.tsx",
      import.meta.url,
    ),
    "utf8",
  )

  assert.match(source, /item\.reason/)
  assert.match(source, /Não disponível/)
  assert.doesNotMatch(source, /unavailableSources[\s\S]{0,200}formatExactCurrency/)
})


test("partial inventory source is explained instead of pretending full coverage", () => {
  const source = readFileSync(
    new URL(
      "../src/features/reports/pages/managerial-balance-sheet-page.tsx",
      import.meta.url,
    ),
    "utf8",
  )

  assert.match(source, /item\.coverage\.join/)
  assert.match(source, /item\.unresolvedItems/)
  assert.match(source, /item\.reason/)
  assert.doesNotMatch(source, /inventoryValue\s*[+\-*/]/)
})
