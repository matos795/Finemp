import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { formatPreciseDecimal } from "../src/lib/formatters/decimal.ts"

// Auditoria: datas ISO cruas, decimais com ponto, códigos técnicos e texto de erro bruto.

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("planning shows dates as dd/mm/aaaa and decimals with comma", () => {
  assert.doesNotMatch(read("features/planning/pages/planning-meetings-page.tsx"), /<td>\{meeting\.scheduledOn\}<\/td>/)
  const actions = read("features/planning/pages/planning-actions-page.tsx")
  assert.doesNotMatch(actions, /<td>\{item\.dueOn \?\? "—"\}<\/td>|` · \$\{item\.dueOn\}`/)
  const goals = read("features/planning/pages/planning-goals-page.tsx")
  assert.match(goals, /formatPreciseDecimal\(goal\.baselineValue\)/)
  assert.match(goals, /formatIsoDate\(goal\.dueOn\)/)
  assert.match(goals, /formatIsoDate\(item\.measuredOn\)/)
  assert.match(goals, /formatPreciseDecimal\(item\.measuredValue\)/)
  assert.doesNotMatch(goals, /medido em \$\{goal\.currentMeasuredOn\}/)
})

test("withholding history shows business labels, not CREATED/UPDATED/DELETED", () => {
  const modal = read("features/financial-entries/components/financial-entry-withholdings-modal.tsx")
  assert.doesNotMatch(modal, /<td>\{event\.action\}<\/td>/)
  assert.match(modal, /FINANCIAL_WITHHOLDING_CREATED: "Incluída"/)
  assert.match(modal, /FINANCIAL_WITHHOLDING_DELETED: "Excluída"/)
})

test("service invoice errors never pass server or network text straight to the user", () => {
  const page = read("features/billing/pages/service-invoices-page.tsx")
  assert.doesNotMatch(page, /setError\(caught instanceof Error \? caught\.message/)
  assert.match(page, /Sua sessão expirou/)
  assert.doesNotMatch(page, /"b-warn"/)
})

test("goal values keep their four-decimal precision without rounding", () => {
  assert.equal(formatPreciseDecimal("1234.5000"), "1.234,50")
  assert.equal(formatPreciseDecimal("0.1235"), "0,1235")
  assert.equal(formatPreciseDecimal("-12.3400"), "-12,34")
  assert.equal(formatPreciseDecimal("1000000"), "1.000.000,00")
  assert.equal(formatPreciseDecimal("-0.0000"), "0,00")
  assert.equal(formatPreciseDecimal("abc"), "abc")
})
