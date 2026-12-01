import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { listStatementItems } from "../src/features/statements/api/statements-api.ts"
import { statementPeriodError } from "../src/features/statements/lib/statement-period.ts"

// #603: período (from/to) já suportado pelo backend nos itens do extrato.

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })

test("from/to are sent only when informed", async () => {
  const calls = []
  globalThis.fetch = async (path) => { calls.push(path); return Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }) }
  await listStatementItems("c1", "b1", { status: "PENDING", from: "2026-11-01", to: "2026-11-30" }, { page: 0, size: 20 })
  await listStatementItems("c1", "b1", { status: undefined, from: "", to: "" }, { page: 0, size: 20 })
  const first = new URL(calls[0], "http://x")
  assert.equal(first.searchParams.get("from"), "2026-11-01")
  assert.equal(first.searchParams.get("to"), "2026-11-30")
  assert.equal(first.searchParams.get("status"), "PENDING")
  const second = new URL(calls[1], "http://x")
  assert.equal(second.searchParams.has("from"), false)
  assert.equal(second.searchParams.has("to"), false)
})

test("an inverted period is reported before asking the server", () => {
  assert.equal(statementPeriodError("2026-11-01", "2026-11-30"), null)
  assert.equal(statementPeriodError("", "2026-11-30"), null)
  assert.match(statementPeriodError("2026-12-01", "2026-11-30"), /anterior/)
})

test("the period filters the list and the tab counts, and resets paging", () => {
  const page = readFileSync(new URL("../src/features/statements/pages/statements-page.tsx", import.meta.url), "utf8")
  const hooks = readFileSync(new URL("../src/features/statements/hooks/use-statement-items.ts", import.meta.url), "utf8")
  assert.match(page, /useStatementItems\(companyId, bankId, \{ status, \.\.\.period \}/)
  assert.match(page, /useStatementItemCounts\(companyId, bankId, period\)/)
  assert.match(page, /useCompanyPage\(companyId, `\$\{bankId\}:\$\{status \?\? ""\}:\$\{period\.from\}:\$\{period\.to\}`\)/)
  assert.match(page, /Limpar período/)
  assert.match(hooks, /listStatementItems\(companyId!, bankId!, \{ status, \.\.\.period \}/)
})

test("an empty period is not reported as an account without imports", async () => {
  const { statementEmptyMessage } = await import("../src/features/statements/lib/statement-period.ts")
  assert.equal(statementEmptyMessage(0, false), "Nenhum extrato importado para esta conta.")
  assert.equal(statementEmptyMessage(0, true), "Nenhum item do extrato neste período.")
  assert.equal(statementEmptyMessage(5, true), "Nada nesta situação.")
  const page = readFileSync(new URL("../src/features/statements/pages/statements-page.tsx", import.meta.url), "utf8")
  assert.match(page, /statementEmptyMessage\(counts\.ALL, Boolean\(period\.from \|\| period\.to\)\)/)
})
