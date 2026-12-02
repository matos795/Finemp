import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  canDrillCategories,
  cashFlowBalanceNote,
  cashFlowColumnLabel,
  cashFlowModeNote,
} from "../src/features/reports/lib/monthly-cash-flow.ts"
import { getMonthlyCashFlowStatement } from "../src/features/reports/api/reports-api.ts"

// #664: Fluxo mensal com líquidos, saldos, total, média, modos e visões do servidor.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("the statement is requested with period, mode and view", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    calls.push(new URL(path, "http://x"))
    return Response.json({})
  }
  await getMonthlyCashFlowStatement("c1", { year: 2026, fromMonth: 2, toMonth: 7, mode: "ALL", view: "QUARTER" })
  const url = calls[0]
  assert.equal(url.pathname, "/api/companies/c1/financial-reports/monthly-cash-flow")
  assert.deepEqual(Object.fromEntries(url.searchParams), { year: "2026", fromMonth: "2", toMonth: "7", mode: "ALL", view: "QUARTER" })
})

test("column labels name months, whole or clipped quarters and the period", () => {
  assert.equal(cashFlowColumnLabel({ firstMonth: 3, lastMonth: 3 }, "MONTH"), "Mar")
  assert.equal(cashFlowColumnLabel({ firstMonth: 4, lastMonth: 6 }, "QUARTER"), "2º tri")
  assert.equal(cashFlowColumnLabel({ firstMonth: 2, lastMonth: 3 }, "QUARTER"), "1º tri (Fev–Mar)")
  assert.equal(cashFlowColumnLabel({ firstMonth: 7, lastMonth: 7 }, "QUARTER"), "3º tri (Jul)")
  assert.equal(cashFlowColumnLabel({ firstMonth: 1, lastMonth: 12 }, "YEAR"), "Ano")
  assert.equal(cashFlowColumnLabel({ firstMonth: 2, lastMonth: 7 }, "YEAR"), "Fev–Jul")
})

test("balances are never estimated: the reason is shown instead", () => {
  assert.equal(cashFlowBalanceNote({ balanceUnavailableReason: null }), "")
  assert.match(cashFlowBalanceNote({ balanceUnavailableReason: "MODE" }), /Só realizado/)
  assert.match(cashFlowBalanceNote({ balanceUnavailableReason: "PERMISSION" }), /contas bancárias/)
  assert.match(cashFlowModeNote("ALL"), /somado aos títulos em aberto/)
})

test("category and title drill-down only in the monthly view of realized or open", () => {
  assert.equal(canDrillCategories("MONTH", "REALIZED"), true)
  assert.equal(canDrillCategories("MONTH", "OPEN"), true)
  assert.equal(canDrillCategories("MONTH", "ALL"), false)
  assert.equal(canDrillCategories("QUARTER", "REALIZED"), false)
  assert.equal(canDrillCategories("YEAR", "OPEN"), false)
})

test("the screen shows server rows, enables every view and mode, and sums nothing", () => {
  const page = read("features/reports/pages/monthly-cash-flow-page.tsx")
  assert.match(page, /useMonthlyCashFlowStatement\(/)
  for (const label of ["Realizado \\+ em aberto", "Fixo e variável", "Trimestral", "Anual"]) {
    assert.match(page, new RegExp(label))
  }
  for (const row of ["data\\.openingBalance", "data\\.closingBalance", "data\\.freeCashFlow", "data\\.variation", "rows\\?\\.net"]) {
    assert.match(page, new RegExp(row))
  }
  // Nenhum controle "Aguardando dado da API": o filtro de centro foi ligado em #674.
  assert.doesNotMatch(page, /PENDING_TITLE|Aguardando dado da API/)
  assert.doesNotMatch(page, /reduce\(|parseFloat|Number\(row|Number\(value/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})
