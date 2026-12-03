import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  newSettlementForm,
  settlementTargetFromEntry,
  toSettlementValues,
} from "../src/features/financial-entries/lib/financial-entry-settlement.ts"
import { PAYMENT_METHODS } from "../src/features/financial-entries/lib/payment-methods.ts"
import { getReceivedPaymentsByMethod } from "../src/features/reports/api/reports-api.ts"
import { paymentMethodLabel } from "../src/features/reports/lib/received-payments.ts"

// #717 (decisão B da #714): forma planejada no lançamento, forma efetiva na baixa.

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

const entry = {
  id: "e1",
  version: 3,
  values: { direction: "INCOME", description: "Mensalidade", nominalAmount: "100.00", dueDate: "2026-07-05", bankAccountId: "b1", paymentMethod: "Boleto" },
  labels: { bankName: "Banco" },
}

test("the settlement form starts without an effective method and never copies the planned one", () => {
  const target = settlementTargetFromEntry(entry)
  assert.equal(target.plannedPaymentMethod, "Boleto")
  const form = newSettlementForm(target, "2026-07-10")
  assert.equal(form.settlementPaymentMethod, "")
  // Não informada → null explícito no corpo; nunca "Boleto".
  assert.equal(toSettlementValues(form).settlementPaymentMethod, null)
  assert.equal(toSettlementValues({ ...form, settlementPaymentMethod: "Pix" }).settlementPaymentMethod, "Pix")
  assert.equal(toSettlementValues({ ...form, settlementPaymentMethod: "  " }).settlementPaymentMethod, null)
})

test("the settlement dialog offers the same payment method catalog as the entry form", () => {
  assert.deepEqual(PAYMENT_METHODS.slice(0, 2), ["Pix", "Boleto"])
  const dialog = read("features/financial-entries/components/financial-entry-settlement-dialog.tsx")
  assert.match(dialog, /import \{ PAYMENT_METHODS \} from "\.\.\/lib\/payment-methods"/)
  assert.match(dialog, /id="bForma"/)
  assert.match(dialog, /<option value="">Não informar<\/option>/)
  const entryDialog = read("features/financial-entries/components/financial-entry-dialog.tsx")
  assert.match(entryDialog, /import \{ PAYMENT_METHODS \} from "\.\.\/lib\/payment-methods"/)
  assert.doesNotMatch(entryDialog, /const PAYMENT_METHODS = \[/)
})

test("the report asks for the chosen basis and keeps the received default", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    calls.push(path)
    return Response.json({ basis: "OPEN", from: "2026-07-01", to: "2026-07-31", totalCount: 0, totalAmount: "0.00", methods: [] })
  }
  await getReceivedPaymentsByMethod("c1", "2026-07-01", "2026-07-31")
  await getReceivedPaymentsByMethod("c1", "2026-07-01", "2026-07-31", "OPEN")
  assert.match(calls[0], /received-by-method\?from=2026-07-01&to=2026-07-31&basis=RECEIVED$/)
  assert.match(calls[1], /basis=OPEN$/)
})

test("an unknown effective method is shown as 'Não informado' without becoming a payment method", () => {
  assert.equal(paymentMethodLabel(null), "Não informado")
  assert.equal(paymentMethodLabel("Pix"), "Pix")
  const page = read("features/reports/pages/received-payments-by-method-page.tsx")
  assert.match(page, /paymentMethodLabel\(method\.paymentMethod\)/)
  // Recebido x A receber, como no protótipo.
  assert.match(page, />\s*Recebido\s*</)
  assert.match(page, />\s*A receber\s*</)
  assert.match(page, /getReceivedPaymentsByMethod\(companyId!, from, to, basis\)/)
  assert.doesNotMatch(page, /reduce\(|parseFloat|Number\(method/)
})
