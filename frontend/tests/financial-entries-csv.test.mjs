import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  ENTRIES_EXPORT_LIMIT,
  EntriesExportTooLargeError,
  financialEntriesCsv,
  financialEntriesCsvFilename,
  loadFinancialEntriesForExport,
} from "../src/features/financial-entries/lib/financial-entries-export.ts"

// #662: exportar o filtro atual de Lançamentos, com os valores do servidor.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

const emptyFilter = { from: "", to: "", direction: "", status: "", bankId: "", categoryId: "", center: "", search: "" }

function entry(overrides = {}) {
  return {
    id: "e1",
    companyId: "c1",
    values: {
      direction: "EXPENSE", description: "Aluguel sintético", nominalAmount: "2000.00", documentDate: "2026-11-01",
      entryDate: "2026-11-01", competence: "2026-11", dueDate: "2026-11-10", paymentDate: "2026-11-12",
      actualPaidAmount: "2010.50", bankAccountId: "b1", categoryId: "k1", partnerId: "p1", resultCenterId: "r1",
      costBehaviorOverride: null, paymentMethod: "PIX", documentNumber: "NF-9", notes: "",
    },
    series: null,
    labels: { bankName: "Conta Sintética", categoryCode: "2.1", categoryName: "Aluguel", partnerName: "Fornecedor Sintético", centerCode: "4.1", centerName: "Financeiro" },
    effectiveCostBehavior: "FIXED",
    effectiveAmount: "2010.50",
    status: "PAID",
    asOfDate: "2026-12-01", createdAt: "x", updatedAt: "x", version: 0,
    ...overrides,
  }
}

test("each entry becomes one row with server values and business labels", () => {
  const lines = financialEntriesCsv([
    entry(),
    entry({
      status: "OVERDUE", effectiveAmount: "99.90", effectiveCostBehavior: "VARIABLE",
      values: { ...entry().values, direction: "INCOME", description: "=perigo", paymentDate: null, actualPaidAmount: null, nominalAmount: "99.90", partnerId: null, resultCenterId: null, documentNumber: "" },
      labels: { bankName: "Conta Sintética", categoryName: "Vendas" },
    }),
  ]).split("\r\n")

  assert.equal(lines[0], "Tipo;Descrição;Cliente/Fornecedor;Categoria;Conta;Centro de resultado;Competência;Vencimento;Pagamento;Situação;Valor nominal;Valor efetivo;Documento;Fixo/Variável")
  assert.equal(lines[1], "Despesa;Aluguel sintético;Fornecedor Sintético;2.1 Aluguel;Conta Sintética;4.1 — Financeiro;11/2026;10/11/2026;12/11/2026;Pago;2000,00;2010,50;NF-9;Fixo")
  assert.equal(lines[2], "Receita;'=perigo;;Vendas;Conta Sintética;;11/2026;10/11/2026;;Vencido;99,90;99,90;;Variável")
})

test("paid income reads 'Recebido' and open entries 'Em aberto'", () => {
  const paidIncome = financialEntriesCsv([entry({ values: { ...entry().values, direction: "INCOME" } })]).split("\r\n")[1]
  assert.match(paidIncome, /;Recebido;/)
  const open = financialEntriesCsv([entry({ status: "OPEN" })]).split("\r\n")[1]
  assert.match(open, /;Em aberto;/)
})

test("file name follows the filter period without company data", () => {
  assert.equal(financialEntriesCsvFilename({ ...emptyFilter, from: "2026-11-01", to: "2026-11-30" }, "2026-12-02"), "lancamentos-2026-11-01-a-2026-11-30.csv")
  assert.equal(financialEntriesCsvFilename(emptyFilter, "2026-12-02"), "lancamentos-2026-12-02.csv")
})

test("export reads every page of the current filter with the largest page size", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    const url = new URL(path, "http://x")
    calls.push(url)
    const page = Number(url.searchParams.get("page"))
    return Response.json({ items: [entry({ id: `e${page}` })], page, size: 100, totalItems: 3, totalPages: 3 })
  }
  const rows = await loadFinancialEntriesForExport("c1", { ...emptyFilter, direction: "EXPENSE", search: " aluguel " })

  assert.deepEqual(rows.map((row) => row.id), ["e0", "e1", "e2"])
  assert.equal(calls.length, 3)
  for (const url of calls) {
    assert.equal(url.searchParams.get("size"), "100")
    assert.equal(url.searchParams.get("direction"), "EXPENSE")
    assert.equal(url.searchParams.get("search"), "aluguel")
  }
})

test("a filter above the limit is refused before downloading every page", async () => {
  let calls = 0
  globalThis.fetch = async () => {
    calls += 1
    return Response.json({ items: [entry()], page: 0, size: 100, totalItems: ENTRIES_EXPORT_LIMIT + 1, totalPages: 51 })
  }
  await assert.rejects(loadFinancialEntriesForExport("c1", emptyFilter), EntriesExportTooLargeError)
  assert.equal(calls, 1)
})

test("the export button is a real handler, not a disabled placeholder", () => {
  const filters = read("features/financial-entries/components/financial-entry-filters.tsx")
  assert.match(filters, /Exportar filtro \(\.csv\)/)
  assert.doesNotMatch(filters, /Exportar filtro \(\.xlsx\)/)
  // A busca digitada vale mesmo antes da espera (debounce) terminar.
  assert.match(filters, /const current = \{ \.\.\.filter, search: searchText \}/)
  assert.match(filters, /onExport\(current\)/)
  const page = read("features/financial-entries/pages/financial-entries-page.tsx")
  assert.match(page, /loadFinancialEntriesForExport\(companyId, current\)/)
  assert.match(page, /downloadCsv\(/)
  for (const source of [filters]) {
    for (const match of source.matchAll(/<button\b[\s\S]*?>/g)) {
      assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
    }
  }
})
