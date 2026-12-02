import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { getMonthlyCashFlowStatement, listMonthlyCashCategoryTotals, listMonthlyCashTitles } from "../src/features/reports/api/reports-api.ts"
import { getOperationalDreStatement } from "../src/features/operational-dre/api/operational-dre-statement-api.ts"
import { getOperationalDreEffects } from "../src/lib/api/presentation-client.ts"
import { cashFlowBalanceNote, cashFlowCsvFilename, cashFlowStatementCsv } from "../src/features/reports/lib/monthly-cash-flow.ts"

// #674: centro de resultado (com subcentros) no Fluxo mensal e na DRE, e exportação do fluxo.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("statements and their drill-downs carry the same result center", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    calls.push(new URL(path, "http://x"))
    return Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 })
  }
  await getMonthlyCashFlowStatement("c1", { year: 2026, fromMonth: 1, toMonth: 12, mode: "REALIZED", view: "MONTH", resultCenterId: "rc1" })
  await listMonthlyCashCategoryTotals("c1", { month: "2026-01", direction: "INCOME", state: "REALIZED", resultCenterId: "rc1" }, 0, 20)
  await listMonthlyCashTitles("c1", { month: "2026-01", direction: "INCOME", state: "REALIZED", categoryId: "k", resultCenterId: "rc1" }, 0, 20)
  await getOperationalDreStatement("c1", { year: 2026, fromMonth: 1, toMonth: 12, view: "MONTH", resultCenterId: "rc1" })
  await getOperationalDreEffects("c1", { month: "2026-01", page: 0, size: 20, resultCenterId: "rc1" })
  await getMonthlyCashFlowStatement("c1", { year: 2026, fromMonth: 1, toMonth: 12, mode: "REALIZED", view: "MONTH" })

  for (const url of calls.slice(0, 5)) assert.equal(url.searchParams.get("resultCenterId"), "rc1", url.pathname)
  assert.equal(calls[5].searchParams.has("resultCenterId"), false)
})

test("balances are explained, never estimated, under a center filter", () => {
  assert.match(cashFlowBalanceNote({ balanceUnavailableReason: "CENTER" }), /empresa toda/)
})

test("the cash flow CSV follows the screen with server values and no formula-like labels", () => {
  const row = (values, total, average) => ({ values, total, average })
  const zero = row(["0.00"], "0.00", "0.00")
  const activity = (name) => ({ activity: name, income: zero, expense: zero, net: zero, incomeFixed: zero, incomeVariable: zero, expenseFixed: zero, expenseVariable: zero })
  const statement = {
    year: 2026, fromMonth: 1, toMonth: 12, mode: "REALIZED", view: "YEAR", columns: [{ firstMonth: 1, lastMonth: 12 }],
    activities: [
      { ...activity("OPERATING"), net: row(["70.00"], "70.00", "5.83"), income: row(["110.00"], "110.00", "9.17") },
      activity("INVESTING"),
      activity("FINANCING"),
    ],
    freeCashFlow: row(["70.00"], "70.00", "5.83"), variation: row(["70.00"], "70.00", "5.83"),
    openingBalance: row(["1000.00"], "1000.00", null), closingBalance: row(["1070.00"], "1070.00", null),
    balanceUnavailableReason: null,
  }
  const lines = cashFlowStatementCsv(statement).split("\r\n")
  assert.equal(lines[0], "Fluxo de caixa;Ano;Total do período;Média mensal")
  assert.equal(lines[1], "Saldo inicial;1000,00;1000,00;")
  assert.equal(lines[2], "Fluxo operacional;70,00;70,00;5,83")
  assert.equal(lines[3], "Recebimentos operacionais;110,00;110,00;9,17")
  assert.ok(lines.includes("Fluxo de caixa livre (operacional + investimento);70,00;70,00;5,83"))
  assert.ok(lines.includes("Saldo final;1070,00;1070,00;"))
  assert.ok(!lines.some((line) => line.startsWith("'")))
  assert.equal(cashFlowCsvFilename(statement), "fluxo-de-caixa-2026-01-a-12-realizado.csv")
  const noBalance = cashFlowStatementCsv({ ...statement, openingBalance: null, closingBalance: null }).split("\r\n")
  assert.equal(noBalance[1], "Saldo inicial;;;")
})

test("both screens filter by center scoped to the company and pass it to every drill-down", () => {
  const hook = read("features/reports/hooks/use-result-center-filter.ts")
  assert.match(hook, /const center = choice\.companyId === companyId \? choice\.id : ""/)
  const flow = read("features/reports/pages/monthly-cash-flow-page.tsx")
  assert.match(flow, /useResultCenterFilter\(companyId\)/)
  assert.match(flow, /resultCenterId: center \|\| undefined,\n\s+\}\)/)
  assert.match(flow, /resultCenterId=\{center \|\| undefined\}/)
  assert.match(flow, /cashFlowStatementCsv\(data\)/)
  const dre = read("features/operational-dre/pages/operational-dre-page.tsx")
  assert.match(dre, /useResultCenterFilter\(companyId\)/)
  assert.match(dre, /resultCenterId=\{effectsTarget\.resultCenterId\}/)
  // Exportar nunca baixa o relatório anterior enquanto o novo carrega.
  assert.match(flow, /disabled=\{!data \|\| statement\.isPlaceholderData\}/)
  assert.match(dre, /disabled=\{!data \|\| statement\.isPlaceholderData\}/)
  assert.match(dre, /if \(!data \|\| statement\.isPlaceholderData\) return/)
  // Enquanto a DRE nova carrega, as células da anterior não abrem detalhes.
  assert.match(dre, /data\.view === "MONTH" && !statement\.isPlaceholderData/)
  for (const source of [flow, dre]) {
    for (const match of source.matchAll(/<button\b[\s\S]*?>/g)) {
      assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
    }
  }
})
