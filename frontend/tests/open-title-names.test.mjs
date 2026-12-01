import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { openTitleCenterLabel, openTitlePartnerLabel } from "../src/features/reports/lib/open-title-labels.ts"

// #619: nomes de parceiro e centro chegam na própria lista de títulos.

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("partner label prefers the group name and falls back to the title's own name", () => {
  assert.equal(openTitlePartnerLabel({ partnerName: "Fornecedor Sintético" }), "Fornecedor Sintético")
  assert.equal(openTitlePartnerLabel({ partnerName: "Fornecedor Sintético" }, "Grupo Sintético"), "Grupo Sintético")
  assert.equal(openTitlePartnerLabel({ partnerName: null }), null)
  // API anterior ao campo: continua sem nome.
  assert.equal(openTitlePartnerLabel({}), null)
})

test("center label shows code and name; no center is blank; an older API stays pending", () => {
  assert.equal(openTitleCenterLabel({ resultCenterId: "c", resultCenterCode: "4.1", resultCenterName: "Financeiro" }), "4.1 — Financeiro")
  assert.equal(openTitleCenterLabel({ resultCenterId: "c", resultCenterCode: null, resultCenterName: "Financeiro" }), "Financeiro")
  assert.equal(openTitleCenterLabel({ resultCenterId: null }), "")
  assert.equal(openTitleCenterLabel({ resultCenterId: "c" }), null)
})

test("the row renders both labels from the list", () => {
  const row = read("features/reports/components/open-title-row.tsx")
  assert.match(row, /openTitlePartnerLabel\(title, partnerName\)/)
  assert.match(row, /openTitleCenterLabel\(title\)/)
  const types = read("features/reports/types/aging.types.ts")
  assert.match(types, /partnerName\?: string \| null/)
  assert.match(types, /resultCenterName\?: string \| null/)
})
