import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  PERIOD_STATUS_FILTERS,
  emptyPeriodFilters,
  periodActionLabel,
  periodFilterError,
  periodFiltersActive,
  periodsEmptyMessage,
} from "../src/features/financial-periods/lib/period-filters.ts"
import { listFinancialPeriods } from "../src/features/financial-periods/api/financial-period-api.ts"

// #611: filtros server-side de períodos financeiros, histórico legível e confirmação ao fechar.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

function capture() {
  const calls = []
  globalThis.fetch = async (path) => {
    calls.push(new URL(path, "http://x"))
    return Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 })
  }
  return calls
}

test("list sends only the active filters to the official endpoint", async () => {
  const calls = capture()
  await listFinancialPeriods("c1", 0, 20)
  await listFinancialPeriods("c1", 2, 20, { from: "2026-01", to: "2026-06", status: "closed" })
  await listFinancialPeriods("c1", 0, 20, { from: "", to: "2026-06", status: "open" })

  assert.equal(calls[0].pathname, "/api/companies/c1/financial-periods")
  for (const key of ["from", "to", "closed"]) assert.equal(calls[0].searchParams.has(key), false, key)
  assert.equal(calls[1].searchParams.get("from"), "2026-01")
  assert.equal(calls[1].searchParams.get("to"), "2026-06")
  assert.equal(calls[1].searchParams.get("closed"), "true")
  assert.equal(calls[1].searchParams.get("page"), "2")
  assert.equal(calls[2].searchParams.has("from"), false)
  assert.equal(calls[2].searchParams.get("closed"), "false")
})

test("an inverted range is caught before calling the API", () => {
  assert.equal(periodFilterError(emptyPeriodFilters), "")
  assert.equal(periodFilterError({ from: "2026-01", to: "2026-01", status: "all" }), "")
  assert.match(periodFilterError({ from: "2026-07", to: "2026-01", status: "all" }), /De.*Até/)
})

test("filters state and empty message distinguish 'nothing registered' from 'nothing matches'", () => {
  assert.equal(periodFiltersActive(emptyPeriodFilters), false)
  assert.equal(periodFiltersActive({ ...emptyPeriodFilters, status: "open" }), true)
  assert.match(periodsEmptyMessage(false), /Nenhum fechamento foi registrado/)
  assert.match(periodsEmptyMessage(true), /filtro/i)
  assert.deepEqual(PERIOD_STATUS_FILTERS.map((option) => option.value), ["all", "closed", "open"])
})

test("history actions get readable labels and unknown codes are kept raw", () => {
  assert.equal(periodActionLabel("FINANCIAL_PERIOD_CLOSED"), "Fechamento")
  assert.equal(periodActionLabel("FINANCIAL_PERIOD_REOPENED"), "Reabertura")
  assert.equal(periodActionLabel("SOMETHING_NEW"), "SOMETHING_NEW")
})

test("the screen wires filters, standard pager and a confirmation before closing", () => {
  const page = read("features/financial-periods/pages/financial-periods-page.tsx")
  assert.match(page, /periodFilterError\(/)
  assert.match(page, /listFinancialPeriods\([\s\S]*?filters/)
  assert.match(page, /<Pager/)
  assert.match(page, /<ConfirmDialog/)
  assert.match(page, /periodActionLabel\(event\.action\)/)
  assert.match(page, /Limpar filtros/)
  // Novo filtro começa da página 1 e não reaproveita a seleção anterior.
  assert.match(page, /useCompanyPage\(\s*companyId,\s*`\$\{filters\.from\}\|\$\{filters\.to\}\|\$\{filters\.status\}`/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})

test("changing the filter key stores page 0, so restoring the old filter does not resurrect its page", async () => {
  const { syncCompanyPageState } = await import("../src/lib/api/use-company-page.ts")
  const onPage3 = { companyId: "c1", resetKey: "a", page: 3 }
  assert.equal(syncCompanyPageState(onPage3, "c1", "a"), onPage3)
  const filtered = syncCompanyPageState(onPage3, "c1", "b")
  assert.deepEqual(filtered, { companyId: "c1", resetKey: "b", page: 0 })
  // De volta ao filtro original: continua na página 1, não na 4.
  assert.equal(syncCompanyPageState(filtered, "c1", "a").page, 0)
  assert.equal(syncCompanyPageState(onPage3, "c2", "a").page, 0)
  const hook = read("lib/api/use-company-page.ts")
  assert.match(hook, /if \(synced !== state\) \{\s*setState\(synced\)/)
})
