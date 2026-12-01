import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { buildCsv, csvCell, decimalTextToCsv } from "../src/lib/export/csv.ts"
import {
  loadOpenTitlesForExport,
  openTitlesCsv,
  openTitlesCsvFilename,
} from "../src/features/reports/lib/open-titles-export.ts"

// #617: exportação CSV dos títulos em aberto, com os números prontos do servidor.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("CSV cells are quoted when needed and protected against formula injection", () => {
  assert.equal(csvCell("simples"), "simples")
  assert.equal(csvCell('com "aspas"; e separador'), '"com ""aspas""; e separador"')
  assert.equal(csvCell("linha\nquebrada"), '"linha\nquebrada"')
  for (const risky of ["=SOMA(A1)", "+1", "-2", "@cmd"]) {
    assert.equal(csvCell(risky), `'${risky}`, risky)
  }
  assert.equal(csvCell(null), "")
  assert.equal(csvCell(42), "42")
})

test("decimal text keeps every digit and uses a comma, without Number()", () => {
  assert.equal(decimalTextToCsv("1234.56"), "1234,56")
  assert.equal(decimalTextToCsv("-0.10"), "-0,10")
  assert.equal(decimalTextToCsv("12345678901234567.89"), "12345678901234567,89")
  assert.equal(decimalTextToCsv("7"), "7")
})

test("the CSV uses semicolons and CRLF; numbers are not treated as formulas", () => {
  const csv = buildCsv(["A", "B"], [["x", { number: "-1,50" }], ["y", { number: "3" }]])
  assert.equal(csv, "A;B\r\nx;-1,50\r\ny;3\r\n")
})

const titles = [
  {
    id: "t1", description: "Mensalidade sintética", direction: "INCOME", nominalAmount: "1500.00",
    competence: "2026-11-01", dueDate: "2026-11-10", paymentDate: null, daysLate: 21, documentNumber: "NF-1",
    documentDate: "2026-11-01", categoryId: "c", band: "OVERDUE_1_30", bankAccountId: "b", partnerId: "p1",
    resultCenterId: "rc1", resultCenterCode: "4.1", resultCenterName: "Financeiro", version: 0,
  },
  {
    id: "t2", description: "=perigo", direction: "INCOME", nominalAmount: "0.01",
    competence: "2026-12-01", dueDate: "2026-12-20", paymentDate: null, daysLate: -19, documentNumber: "",
    documentDate: "2026-12-01", categoryId: "c", band: "DUE_0_30", bankAccountId: "b", partnerId: null,
    resultCenterId: null, version: 0,
  },
]

test("open titles become rows with server values, partner names and band labels", () => {
  const csv = openTitlesCsv(titles, new Map([["p1", "Cliente Sintético"]]), true)
  const lines = csv.split("\r\n")
  assert.equal(lines[0], "Cliente;Descrição;Documento;Data do documento;Competência;Vencimento;Dias de atraso;Faixa;Centro de resultado;Valor")
  assert.equal(lines[1], "Cliente Sintético;Mensalidade sintética;NF-1;01/11/2026;11/2026;10/11/2026;21;Vencido 1 a 30 dias;4.1 — Financeiro;1500,00")
  assert.equal(lines[2], ";'=perigo;;01/12/2026;12/2026;20/12/2026;0;A vencer até 30 dias;;0,01")
  assert.match(openTitlesCsv([], new Map(), false), /^Fornecedor;/)
})

test("file name says what was exported and when, without company data", () => {
  assert.equal(openTitlesCsvFilename("INCOME", "2026-12-01"), "contas-a-receber-em-aberto-2026-12-01.csv")
  assert.equal(openTitlesCsvFilename("EXPENSE", "2026-12-01", "DUE_0_30"), "contas-a-pagar-em-aberto-2026-12-01-due-0-30.csv")
})

test("export loads every page of titles and of partner names with the current filter", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    const url = new URL(path, "http://x")
    calls.push(url)
    const page = Number(url.searchParams.get("page"))
    if (url.pathname.endsWith("/by-partner")) {
      return Response.json({ items: [{ partnerId: "p1", partnerName: "Cliente Sintético", titleCount: 1, nominalAmount: "1500.00" }], page, size: 100, totalItems: 1, totalPages: 1 })
    }
    return Response.json({ items: [titles[page]], page, size: 100, totalItems: 2, totalPages: 2 })
  }
  const filter = { direction: "INCOME", asOf: "2026-12-01", scope: "ALL", band: "OVERDUE_1_30" }
  const result = await loadOpenTitlesForExport("c1", filter)

  assert.deepEqual(result.titles.map((title) => title.id), ["t1", "t2"])
  assert.equal(result.partnerNames.get("p1"), "Cliente Sintético")
  for (const url of calls) {
    assert.equal(url.searchParams.get("size"), "100")
    assert.equal(url.searchParams.get("band"), "OVERDUE_1_30")
    assert.equal(url.searchParams.get("asOf"), "2026-12-01")
  }
})

test("the screen exports through a real handler instead of a disabled placeholder", () => {
  const page = read("features/reports/pages/open-titles-page.tsx")
  assert.match(page, /Exportar \(\.csv\)/)
  assert.doesNotMatch(page, /Exportar \(\.xlsx\)/)
  assert.match(page, /loadOpenTitlesForExport\(/)
  assert.match(page, /downloadCsv\(/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})

test("the partner name sent with the title wins over the by-partner lookup", () => {
  const csv = openTitlesCsv([{ ...titles[0], partnerName: "Nome da lista" }], new Map([["p1", "Outro"]]), true)
  assert.match(csv.split("\r\n")[1], /^Nome da lista;/)
})
