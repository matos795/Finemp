import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  createManagerialBalanceAdjustment,
  listManagerialBalanceAdjustments,
  setManagerialBalanceAdjustmentActive,
  updateManagerialBalanceAdjustment,
} from "../src/features/reports/api/managerial-balance-adjustments-api.ts"
import {
  findNavigationByPath,
  navigationModules,
} from "../src/components/layout/navigation.ts"

const originalFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = originalFetch
})

test("balance complements route is published with view or manage permission", () => {
  const item = findNavigationByPath(
    navigationModules,
    "/reports/balance/adjustments",
  ).item

  assert.equal(item.id, "balCompl")
  assert.deepEqual(
    item.permissions,
    ["BALANCE_SHEET_VIEW", "FINANCIAL_ENTRY_MANAGE"],
  )

  const router = readFileSync(
    new URL("../src/app/router/app-router.tsx", import.meta.url),
    "utf8",
  )

  assert.match(
    router,
    /path="\/reports\/balance\/adjustments"[\s\S]*?BALANCE_SHEET_VIEW[\s\S]*?FINANCIAL_ENTRY_MANAGE[\s\S]*?<ManagerialBalanceAdjustmentsPage/,
  )
})

test("balance complement API preserves exact decimal and optimistic version", async () => {
  const calls = []

  globalThis.fetch = async (path, options = {}) => {
    calls.push({ path: String(path), options })

    if (path === "/api/auth/csrf") {
      return Response.json({
        headerName: "X-CSRF-TOKEN",
        token: "csrf-token",
      })
    }

    return Response.json({
      id: "adjustment-1",
      description: "Crédito sintético",
      group: "OUTROS_CREDITOS",
      amount: "1234.50",
      validFrom: "2026-01-01",
      validUntil: null,
      active: true,
      version: 4,
    })
  }

  const values = {
    description: "Crédito sintético",
    group: "OUTROS_CREDITOS",
    amount: "1234.50",
    validFrom: "2026-01-01",
    validUntil: null,
  }

  await createManagerialBalanceAdjustment("company-1", values)
  await updateManagerialBalanceAdjustment(
    "company-1",
    { id: "adjustment-1", version: 3 },
    values,
  )
  await setManagerialBalanceAdjustmentActive(
    "company-1",
    { id: "adjustment-1", version: 4 },
    false,
  )

  const writes = calls.filter(
    (call) =>
      call.path !== "/api/auth/csrf" &&
      call.options.method,
  )

  assert.equal(
    writes[0].path,
    "/api/companies/company-1/managerial-balance/adjustments",
  )
  assert.equal(
    JSON.parse(writes[0].options.body).amount,
    "1234.50",
  )
  assert.equal(
    JSON.parse(writes[0].options.body).expectedVersion,
    null,
  )

  assert.equal(
    writes[1].path,
    "/api/companies/company-1/managerial-balance/adjustments/adjustment-1",
  )
  assert.equal(
    JSON.parse(writes[1].options.body).expectedVersion,
    3,
  )

  assert.equal(
    writes[2].path,
    "/api/companies/company-1/managerial-balance/adjustments/adjustment-1/deactivate?expectedVersion=4",
  )
})

test("balance complement list keeps active filter on the server", async () => {
  const calls = []

  globalThis.fetch = async (path, options = {}) => {
    calls.push({ path: String(path), options })
    return Response.json([])
  }

  await listManagerialBalanceAdjustments("company-1", true)
  await listManagerialBalanceAdjustments("company-1", false)
  await listManagerialBalanceAdjustments("company-1")

  assert.equal(
    calls[0].path,
    "/api/companies/company-1/managerial-balance/adjustments?active=true",
  )
  assert.equal(
    calls[1].path,
    "/api/companies/company-1/managerial-balance/adjustments?active=false",
  )
  assert.equal(
    calls[2].path,
    "/api/companies/company-1/managerial-balance/adjustments",
  )
  assert.equal(calls[0].options.cache, "no-store")
})

test("balance complement page does not calculate balance sheet totals in React", () => {
  const source = readFileSync(
    new URL(
      "../src/features/reports/pages/managerial-balance-adjustments-page.tsx",
      import.meta.url,
    ),
    "utf8",
  )

  assert.match(source, /Complementos patrimoniais/)
  assert.match(source, /FINANCIAL_ENTRY_MANAGE/)
  assert.match(source, /status === 409/)
  assert.match(source, /setDialog\(null\)/)
  assert.match(source, /parseMoneyInput/)
  assert.doesNotMatch(
    source,
    /patrimonioLiquido|totalAtivo|totalPassivo|\.reduce\(/,
  )
})
