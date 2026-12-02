import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  dreColumnLabel,
  dreCsvFilename,
  dreStatementCsv,
  formatDrePercent,
  hasDepreciation,
} from "../src/features/operational-dre/lib/dre-statement.ts"
import { getOperationalDreStatement } from "../src/features/operational-dre/api/operational-dre-statement-api.ts"

// #666: DRE do período com total/média/AV%, margens, visões, categorias e exportação.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

const row = (values, total, average, verticalPercent) => ({ values, total, average, verticalPercent })
const zeroRow = row(["0.00", "0.00"], "0.00", "0.00", "0.0")

function statement() {
  const lines = ["REC", "DED", "CUS", "DCOM", "DADM", "DPES", "DTRI", "OUT", "DEP", "RFIN", "DFIN", "IR"].map((line) => ({
    line,
    row: zeroRow,
    categories: [],
  }))
  lines[0] = {
    line: "REC",
    row: row(["1000.00", "500.00"], "1500.00", "750.00", "100.0"),
    categories: [{ categoryId: "k1", code: "1.1.1", name: "Vendas", row: row(["1000.00", "500.00"], "1500.00", "750.00", "100.0") }],
  }
  return {
    year: 2026, fromMonth: 1, toMonth: 4, view: "QUARTER", partial: true, coverage: ["FINANCIAL_ENTRIES"],
    columns: [{ firstMonth: 1, lastMonth: 3 }, { firstMonth: 4, lastMonth: 4 }],
    lines,
    subtotals: { netRevenue: lines[0].row, grossProfit: lines[0].row, ebitda: lines[0].row, ebit: lines[0].row, profitBeforeTax: lines[0].row, netResult: lines[0].row },
    operatingExpenses: zeroRow,
    financialResult: zeroRow,
    margins: { gross: { values: ["100.0", null], total: "100.0" }, ebitda: { values: ["100.0", null], total: "100.0" }, net: { values: ["58.5", null], total: "72.3" } },
  }
}

test("the statement is requested with period and view", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    calls.push(new URL(path, "http://x"))
    return Response.json({})
  }
  await getOperationalDreStatement("c1", { year: 2026, fromMonth: 1, toMonth: 4, view: "QUARTER" })
  assert.equal(calls[0].pathname, "/api/companies/c1/financial-reports/operational-dre/statement")
  assert.deepEqual(Object.fromEntries(calls[0].searchParams), { year: "2026", fromMonth: "1", toMonth: "4", view: "QUARTER" })
})

test("labels, percentages and depreciation visibility come straight from the server values", () => {
  assert.equal(dreColumnLabel({ firstMonth: 4, lastMonth: 4 }, "QUARTER"), "2º tri (Abr)")
  assert.equal(dreColumnLabel({ firstMonth: 1, lastMonth: 12 }, "YEAR"), "Ano")
  assert.equal(formatDrePercent("72.3"), "72,3%")
  assert.equal(formatDrePercent("-20.0"), "-20,0%")
  assert.equal(formatDrePercent(null), "—")
  assert.equal(hasDepreciation(statement()), false)
  const withDep = statement()
  withDep.lines[8] = { line: "DEP", row: row(["0.00", "-12.00"], "-12.00", "-3.00", "-0.8"), categories: [] }
  assert.equal(hasDepreciation(withDep), true)
})

test("CSV follows the screen order with categories, subtotals, groups and margins", () => {
  const lines = dreStatementCsv(statement()).split("\r\n")
  assert.equal(lines[0], "DRE;1º tri;2º tri (Abr);Total do período;Média mensal;AV%")
  assert.equal(lines[1], "Receita bruta;1000,00;500,00;1500,00;750,00;100,0")
  assert.equal(lines[2], "    1.1.1 Vendas;1000,00;500,00;1500,00;750,00;100,0")
  // Subtotal sem o "=" inicial, para o Excel não tratar como fórmula.
  assert.ok(lines.includes("Receita líquida;1000,00;500,00;1500,00;750,00;100,0"))
  assert.ok(lines.includes("(−) Despesas operacionais;0,00;0,00;0,00;0,00;0,0"))
  assert.ok(lines.includes("Margem líquida (%);58,5;;72,3;;"))
  assert.ok(!lines.some((line) => line.startsWith("(−) Depreciação")))
  assert.equal(dreCsvFilename({ year: 2026, fromMonth: 1, toMonth: 4 }), "dre-operacional-2026-01-a-04.csv")
})

test("the screen reads the server statement, enables views, open/close and export, and sums nothing", () => {
  const page = read("features/operational-dre/pages/operational-dre-page.tsx")
  assert.match(page, /useOperationalDreStatement\(/)
  for (const label of ["Trimestral", "Anual", "Abrir tudo", "Fechar tudo", "Exportar \\(\\.csv\\)"]) {
    assert.match(page, new RegExp(label))
  }
  assert.match(page, /data\.margins\[item\.margin\]/)
  // O detalhe usa o ano da DRE exibida, não o recém-escolhido ainda carregando.
  assert.match(page, /month: monthOf\(data\.year, column\.firstMonth - 1\)/)
  assert.doesNotMatch(page, /monthOf\(year,/)
  assert.match(page, /data\[item\.group\]/)
  // Nenhum controle "Aguardando dado da API": o filtro de centro foi ligado em #674.
  assert.doesNotMatch(page, /PENDING_TITLE|Aguardando dado da API/)
  assert.doesNotMatch(page, /reduce\(|parseFloat|Number\(value/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
  const structure = read("features/operational-dre/lib/dre-structure.ts")
  assert.doesNotMatch(structure, /type: "pending"/)
})
