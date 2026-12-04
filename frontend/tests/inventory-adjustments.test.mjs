import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { ApiError } from "../src/lib/api/api-client.ts"
import { createInventoryAdjustment } from "../src/features/inventory/api/inventory-adjustments-api.ts"
import {
  INVENTORY_ADJUSTMENT_REASON_SUGGESTIONS,
  buildInventoryAdjustmentRequest,
  inventoryAdjustmentErrorMessage,
  inventoryAdjustmentInvalidationKeys,
  parseInventoryDecimalInput,
} from "../src/features/inventory/lib/inventory-adjustment-form.ts"

const originalFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

function form(overrides = {}) {
  return {
    productId: "p1",
    type: "COUNT",
    adjustmentDate: "2026-03-10",
    quantity: "1",
    unitCost: "",
    reason: "Inventário",
    note: "",
    ...overrides,
  }
}

test("COUNT sends only countedQuantity and never a frontend delta", () => {
  const result = buildInventoryAdjustmentRequest(form({ quantity: "12,500", unitCost: "9" }))

  assert.equal(result.ok, true)
  assert.deepEqual(result.request, {
    productId: "p1",
    type: "COUNT",
    adjustmentDate: "2026-03-10",
    quantity: null,
    countedQuantity: "12.500",
    unitCost: null,
    reason: "Inventário",
    note: null,
    expectedVersion: null,
  })
})

test("COUNT accepts a zero count because the backend allows an empty shelf", () => {
  const result = buildInventoryAdjustmentRequest(form({ quantity: "0" }))
  assert.equal(result.ok, true)
  assert.equal(result.request.countedQuantity, "0")
})

test("INBOUND keeps exact decimal text for quantity and cost", () => {
  const result = buildInventoryAdjustmentRequest(form({
    type: "INBOUND",
    quantity: "1234567890.125",
    unitCost: "0,1235",
    reason: "  Bonificação ",
    note: "  lote sintético ",
  }))

  assert.equal(result.ok, true)
  assert.deepEqual(result.request, {
    productId: "p1",
    type: "INBOUND",
    adjustmentDate: "2026-03-10",
    quantity: "1234567890.125",
    countedQuantity: null,
    unitCost: "0.1235",
    reason: "Bonificação",
    note: "lote sintético",
    expectedVersion: null,
  })
})

test("INBOUND blank cost is sent as null so the backend applies the current average", () => {
  const result = buildInventoryAdjustmentRequest(form({ type: "INBOUND", quantity: "5", unitCost: "  " }))
  assert.equal(result.ok, true)
  assert.equal(result.request.unitCost, null)
})

test("OUTBOUND sends a positive quantity and never a cost", () => {
  const result = buildInventoryAdjustmentRequest(form({ type: "OUTBOUND", quantity: "3,25", unitCost: "10" }))

  assert.equal(result.ok, true)
  assert.equal(result.request.quantity, "3.25")
  assert.equal(result.request.unitCost, null)
  assert.equal(result.request.countedQuantity, null)
  assert.doesNotMatch(result.request.quantity, /^-/)
})

test("pt-BR decimal input follows the app convention without Number()", () => {
  assert.equal(parseInventoryDecimalInput("1.500", 3, 16), "1500")
  assert.equal(parseInventoryDecimalInput("1.500,25", 3, 16), "1500.25")
  assert.equal(parseInventoryDecimalInput("0.125", 3, 16), "0.125")
  assert.equal(parseInventoryDecimalInput("12,5", 3, 16), "12.5")
  assert.equal(parseInventoryDecimalInput("1.5", 3, 16), "1.5")
  assert.equal(parseInventoryDecimalInput("1.50,0", 3, 16), null)
  assert.equal(parseInventoryDecimalInput("9999999999999999", 3, 16), "9999999999999999")
  assert.equal(parseInventoryDecimalInput("99999999999999999", 3, 16), null)
  assert.equal(parseInventoryDecimalInput("000000000000000001", 3, 16), "000000000000000001")
})

test("values beyond NUMERIC(19,3)/(19,4) are rejected before reaching the backend", () => {
  assert.equal(buildInventoryAdjustmentRequest(form({ quantity: "99999999999999999" })).ok, false)
  assert.equal(
    buildInventoryAdjustmentRequest(form({ type: "INBOUND", quantity: "1", unitCost: "9999999999999999" })).ok,
    false,
  )
  assert.equal(
    buildInventoryAdjustmentRequest(form({ type: "INBOUND", quantity: "1", unitCost: "999999999999999,9999" })).ok,
    true,
  )
})

test("frontend rejects only obvious input errors and keeps business rules in the backend", () => {
  const invalid = [
    form({ productId: "" }),
    form({ adjustmentDate: "" }),
    form({ quantity: "" }),
    form({ quantity: "-1" }),
    form({ quantity: "1.2345" }),
    form({ type: "INBOUND", quantity: "0" }),
    form({ type: "OUTBOUND", quantity: "0,000" }),
    form({ type: "INBOUND", quantity: "1", unitCost: "0" }),
    form({ type: "INBOUND", quantity: "1", unitCost: "1.23456" }),
    form({ type: "INBOUND", quantity: "1e3" }),
    form({ reason: " x " }),
    form({ reason: "x".repeat(121) }),
    form({ note: "x".repeat(501) }),
  ]

  for (const item of invalid) {
    const result = buildInventoryAdjustmentRequest(item)
    assert.equal(result.ok, false, JSON.stringify(item))
    assert.ok(result.message.length > 0)
  }
})

test("reason suggestions are UX hints only and the field stays free text", () => {
  assert.ok(INVENTORY_ADJUSTMENT_REASON_SUGGESTIONS.includes("Perda/Avaria"))
  const result = buildInventoryAdjustmentRequest(form({ reason: "Motivo livre sintético" }))
  assert.equal(result.ok, true)
  assert.equal(result.request.reason, "Motivo livre sintético")

  const dialog = read("features/inventory/components/inventory-adjustment-dialog.tsx")
  assert.match(dialog, /<datalist/)
  assert.doesNotMatch(dialog, /<select[^>]*id="inventoryAdjustmentReason"/)
})

test("useful messages for backend errors, including both 409 codes", () => {
  const negative = inventoryAdjustmentErrorMessage(
    new ApiError(409, "x", "INVENTORY_NEGATIVE_HISTORY"),
  )
  const cost = inventoryAdjustmentErrorMessage(
    new ApiError(409, "x", "INVENTORY_COST_HISTORY_INVALID"),
  )

  assert.match(negative, /saldo negativo/i)
  assert.match(cost, /custo/i)
  assert.notEqual(negative, cost)
  assert.match(inventoryAdjustmentErrorMessage(new ApiError(409, "x", "INVENTORY_ADJUSTMENT_INACTIVE_PRODUCT")), /inativo/i)
  assert.match(inventoryAdjustmentErrorMessage(new ApiError(400, "x", "INVALID_INVENTORY_ADJUSTMENT")), /Confira/)
  assert.match(inventoryAdjustmentErrorMessage(new ApiError(403, "x", "INVENTORY_ACCESS_DENIED")), /permiss|acesso/i)
  assert.match(inventoryAdjustmentErrorMessage(new ApiError(404, "x", "INVENTORY_ADJUSTMENT_NOT_FOUND")), /produto/i)
  assert.match(inventoryAdjustmentErrorMessage(new Error("network")), /Não foi possível/)
})

test("success invalidates products and adjustments of the current Company only", () => {
  assert.deepEqual(inventoryAdjustmentInvalidationKeys("c1"), [
    ["inventory-products", "c1"],
    ["inventory-adjustments", "c1"],
  ])
})

test("adjustment API posts the built request to the Company-scoped route", async () => {
  const calls = []
  globalThis.fetch = async (path, init = {}) => {
    if (path === "/api/auth/csrf") {
      return Response.json({ headerName: "X-CSRF-TOKEN", token: "csrf" })
    }
    calls.push({ path, method: init.method, body: init.body })
    return Response.json({ id: "a1" }, { status: 201 })
  }

  const built = buildInventoryAdjustmentRequest(form({ type: "INBOUND", quantity: "2.5", unitCost: "" }))
  await createInventoryAdjustment("c 1", built.request)

  assert.equal(calls[0].path, "/api/companies/c%201/inventory/adjustments")
  assert.equal(calls[0].method, "POST")
  assert.deepEqual(JSON.parse(calls[0].body), built.request)
})

test("Produtos e saldos exposes adjustment actions only to INVENTORY_MANAGE", () => {
  const page = read("features/inventory/pages/inventory-products-page.tsx")

  assert.match(page, /canManage \? \([\s\S]*Ajuste \/ inventário/)
  assert.match(page, /setAdjustment\(\{\}\)/)
  assert.match(page, /product\.active \? \([\s\S]*setAdjustment\(\{ product \}\)[\s\S]*Ajustar/)
  assert.match(page, /adjustment && companyId && canManage \?/)
  assert.match(page, /<InventoryAdjustmentDialog/)
  // Company switch remounts the page, which discards dialog state.
  assert.match(page, /key=\{selectedCompany\?\.id \?\? "no-company"\}/)
})

test("dialog keeps the decision in the backend and stays open on errors", () => {
  const dialog = read("features/inventory/components/inventory-adjustment-dialog.tsx")
  const lib = read("features/inventory/lib/inventory-adjustment-form.ts")

  assert.match(dialog, /Quantidade contada/)
  assert.match(dialog, /custo médio vigente/)
  assert.match(dialog, /type === "INBOUND" \?/)
  assert.match(dialog, /buildInventoryAdjustmentRequest/)
  assert.match(dialog, /onError: \(caught\) => setError\(inventoryAdjustmentErrorMessage\(caught\)\)/)
  assert.match(dialog, /inventoryAdjustmentInvalidationKeys\(companyId\)/)
  assert.match(dialog, /active: "true"/)
  // Saved callback only while mounted: a Company switch must not toast in the next Company.
  assert.match(dialog, /save\.mutate\(built\.request, \{ onSuccess: \(\) => onSaved\(\) \}\)/)

  for (const source of [dialog, lib]) {
    assert.doesNotMatch(source, /Number\(|parseFloat\(|parseInt\(/)
    assert.doesNotMatch(source, /averageUnitCost|quantityDelta/)
  }
})
