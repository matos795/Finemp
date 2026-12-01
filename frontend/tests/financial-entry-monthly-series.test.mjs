import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { createMonthlyFinancialEntrySeries } from "../src/features/financial-entries/api/financial-entries-api.ts"
import { parseRepeatMonths, repeatDoneMessage } from "../src/features/financial-entries/lib/financial-entry-repeat.ts"

// #607: série mensal pelo contrato existente (monthly-entry-series.md).

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })
const KEY = "k0000000-0000-4000-8000-000000000001"

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("the monthly series posts quantity and the same values with Idempotency-Key", async () => {
  const calls = []
  globalThis.fetch = async (path, options = {}) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    calls.push({ path, options })
    return Response.json({ companyId: "c1", commandId: KEY, seriesId: "s1", items: [{ entryId: "e1" }, { entryId: "e2" }] }, { status: 201 })
  }
  const values = { direction: "EXPENSE", description: "Aluguel fictício", nominalAmount: "1500.00" }
  const receipt = await createMonthlyFinancialEntrySeries("c1", 12, values, KEY)
  assert.equal(calls[0].path, "/api/companies/c1/financial-entry-series/monthly")
  assert.equal(calls[0].options.method, "POST")
  assert.equal(new Headers(calls[0].options.headers).get("Idempotency-Key"), KEY)
  assert.deepEqual(JSON.parse(calls[0].options.body), { quantity: 12, values })
  assert.equal(receipt.items.length, 2)
})

test("quantity follows the backend range 2–120 and is an integer", () => {
  assert.deepEqual(parseRepeatMonths("12"), { ok: true, quantity: 12 })
  assert.deepEqual(parseRepeatMonths(" 2 "), { ok: true, quantity: 2 })
  assert.deepEqual(parseRepeatMonths("120"), { ok: true, quantity: 120 })
  for (const bad of ["1", "121", "0", "", "3.5", "doze"]) {
    assert.equal(parseRepeatMonths(bad).ok, false, bad)
  }
})

test("the done message counts what the backend created", () => {
  assert.equal(repeatDoneMessage({ items: new Array(12).fill({}) }), "12 lançamentos mensais criados.")
})

test("the create dialog offers monthly repetition with its real effect; edit does not", () => {
  const dialog = read("features/financial-entries/components/financial-entry-dialog.tsx")
  const hook = read("features/financial-entries/hooks/use-save-financial-entry.ts")
  assert.match(dialog, /Repetir todo mês/)
  assert.match(dialog, /!editing && !createOverride/)
  assert.match(dialog, /o mesmo valor/)
  assert.match(dialog, /só no primeiro/)
  assert.match(hook, /createMonthlyFinancialEntrySeries\(/)
  assert.match(hook, /repeatMonths/)
})
