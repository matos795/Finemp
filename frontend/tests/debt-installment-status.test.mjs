import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  debtInstallmentStatusBadge,
  debtInstallmentStatusLabel,
} from "../src/features/debt/lib/debt-installment-status.ts"

test("derived installment statuses have Portuguese labels (#772)", () => {
  assert.equal(debtInstallmentStatusLabel("SCHEDULED"), "Sem lançamento")
  assert.equal(debtInstallmentStatusLabel("OPEN"), "Em aberto")
  assert.equal(debtInstallmentStatusLabel("OVERDUE"), "Vencida")
  assert.equal(debtInstallmentStatusLabel("PAID"), "Paga")
  assert.equal(debtInstallmentStatusLabel(undefined), "—")
})

test("overdue and paid installments use distinct badges", () => {
  assert.equal(debtInstallmentStatusBadge("OVERDUE"), "badge b-bad")
  assert.equal(debtInstallmentStatusBadge("PAID"), "badge b-ok")
  assert.equal(debtInstallmentStatusBadge(null), "badge b-neu")
})

test("schedule dialog shows the derived situation column", () => {
  const page = readFileSync(
    new URL("../src/features/debt/pages/debt-origin-page.tsx", import.meta.url),
    "utf8",
  )
  assert.match(page, /<th>Situação<\/th>/)
  assert.match(page, /debtInstallmentStatusLabel\(/)
})
