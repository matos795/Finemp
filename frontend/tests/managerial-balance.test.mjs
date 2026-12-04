import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  createManagerialBalanceAdjustment,
  deactivateManagerialBalanceAdjustment,
  listManagerialBalanceAdjustments,
  updateManagerialBalanceAdjustment,
} from "../src/features/reports/api/managerial-balance-api.ts"
import {
  findNavigationByPath,
  navigationModules,
} from "../src/components/layout/navigation.ts"

const originalFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = originalFetch
})

test("Balanço patrimonial leaves placeholder state and opens the manual complements screen", () => {
  const router = readFileSync(
    new URL("../src/app/router/app-router.tsx", import.meta.url),
    "utf8",
  )
  const page = readFileSync(
    new URL("../src/features/reports/pages/managerial-balance-page.tsx", import.meta.url),
    "utf8",
  )

  const item = findNavigationByPath(
    navigationModules,
    "/reports/balance-sheet",
  ).item

  assert.equal(item.id, "bal")
  assert.deepEqual(item.permissions, [
    "BALANCE_SHEET_VIEW",
    "BALANCE_SHEET_MANAGE",
  ])
  assert.match(
    router,
    /path="\/reports\/balance-sheet"[\s\S]*?<ManagerialBalancePage/,
  )
  assert.match(page, /Balanço gerencial — complementos patrimoniais/)
  assert.match(page, /ainda não representa, sozinha, o total do Ativo/)
  assert.match(page, /BALANCE_SHEET_MANAGE/)
  assert.doesNotMatch(page, /Number\(|parseFloat|parseInt/)
})

test("managerial balance API preserves exact amount text and optimistic version", async () => {
  const calls = []
  globalThis.fetch = async (path, options = {}) => {
    calls.push({ path, options })

    if (path === "/api/auth/csrf") {
      return Response.json({
        headerName: "X-CSRF-TOKEN",
        token: "test-csrf",
      })
    }

    return Response.json({
      id: "a1",
      group: "OTHER_CURRENT_ASSETS",
      description: "Depósito judicial",
      amount: "1234.50",
      validFrom: "2026-01-01",
      validUntil: null,
      active: true,
      version: 4,
    })
  }

  await listManagerialBalanceAdjustments("company-1")
  await createManagerialBalanceAdjustment("company-1", {
    group: "OTHER_CURRENT_ASSETS",
    description: "Depósito judicial",
    amount: "1234.50",
    validFrom: "2026-01-01",
    validUntil: null,
    expectedVersion: null,
  })
  await updateManagerialBalanceAdjustment("company-1", "a1", {
    group: "OTHER_CURRENT_ASSETS",
    description: "Depósito judicial atualizado",
    amount: "1234.57",
    validFrom: "2026-01-01",
    validUntil: "2027-01-31",
    expectedVersion: 4,
  })
  await deactivateManagerialBalanceAdjustment("company-1", "a1", 5)

  assert.equal(
    calls[0].path,
    "/api/companies/company-1/managerial-balance/adjustments",
  )
  assert.equal(calls[2].options.method, "POST")
  assert.match(calls[2].options.body, /"amount":"1234.50"/)
  assert.equal(calls[4].options.method, "PUT")
  assert.match(calls[4].options.body, /"amount":"1234.57"/)
  assert.match(calls[4].options.body, /"expectedVersion":4/)
  assert.equal(
    calls[6].path,
    "/api/companies/company-1/managerial-balance/adjustments/a1/deactivate?expectedVersion=5",
  )
  assert.equal(calls[6].options.method, "POST")
})
