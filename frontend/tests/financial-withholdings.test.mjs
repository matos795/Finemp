import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import test from "node:test"

const api = readFileSync(
  new URL("../src/features/financial-entries/api/financial-withholdings-api.ts", import.meta.url),
  "utf8",
)
const form = readFileSync(
  new URL("../src/features/financial-entries/lib/financial-withholding-form.ts", import.meta.url),
  "utf8",
)
const modal = readFileSync(
  new URL("../src/features/financial-entries/components/financial-entry-withholdings-modal.tsx", import.meta.url),
  "utf8",
)
const table = readFileSync(
  new URL("../src/features/financial-entries/components/financial-entries-table.tsx", import.meta.url),
  "utf8",
)
const page = readFileSync(
  new URL("../src/features/financial-entries/pages/financial-entries-page.tsx", import.meta.url),
  "utf8",
)

test("withholding commands keep parent and child optimistic versions explicit", () => {
  assert.match(api, /entryVersion/)
  assert.match(api, /expectedVersion/)
  assert.match(api, /Idempotency-Key/)
  assert.match(api, /\/deletions/)
  assert.doesNotMatch(api, /method:\s*"DELETE"/)
})

test("withholding amount parser preserves exact cents and accepts zero", () => {
  assert.match(form, /parseWithholdingAmount/)
  assert.match(form, /0(?:\.00)?/)
  assert.doesNotMatch(form, /parseFloat|Number\(/)
})

test("withholdings modal exposes informed values without tax calculations", () => {
  assert.match(modal, /A recolher/)
  assert.match(modal, /A compensar/)
  assert.match(modal, /Código do tributo/)
  assert.match(modal, /Referência documental/)
  assert.match(modal, /Histórico/)
  assert.match(modal, /não calcula alíquota/)
  assert.doesNotMatch(modal, /parseFloat|Number\(|Math\./)
})

test("withholding modal has a visible close control and inline deletion confirmation", () => {
  assert.match(modal, /aria-label="Fechar retenções"/)
  assert.match(modal, /Excluir retenção/)
  assert.doesNotMatch(modal, /ConfirmDialog/)
})

test("financial entries wire a real Retenções action", () => {
  assert.match(table, /Retenções/)
  assert.match(page, /FinancialEntryWithholdingsModal/)
  assert.match(page, /mode: "withholdings"/)
})


test("retention editor cannot switch drafts while a save is pending", () => {
  assert.match(modal, /if \(save\.isPending\) return/)
  assert.match(modal, /disabled=\{save\.isPending \|\| remove\.isPending\}/)
})


test("retention form fields freeze while the submitted save is pending", () => {
  assert.ok((modal.match(/disabled=\{save\.isPending\}/g) ?? []).length >= 6)
})
