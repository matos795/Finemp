import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { listInventoryKardex } from "../src/features/inventory/api/inventory-kardex-api.ts"
import {
  KARDEX_COVERAGE_NOTICE,
  formatKardexCost,
  formatKardexQuantity,
  inventoryKardexQueryKey,
  kardexAdjustmentTypeLabel,
  kardexPlaceholder,
} from "../src/features/inventory/lib/inventory-kardex.ts"

const originalFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("Kardex API sends only the filled filters to the Company-scoped route", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    calls.push(path)
    return Response.json({ partial: true, coverage: ["MANUAL_ADJUSTMENTS"], summary: null, items: [], page: 0, size: 50, totalItems: 0, totalPages: 0 })
  }

  await listInventoryKardex("c 1", { productId: "", from: "", to: "", origin: "" }, 0)
  await listInventoryKardex("c1", { productId: "p1", from: "2026-01-01", to: "2026-01-31", origin: "MANUAL_ADJUSTMENT" }, 2)

  const first = new URL(calls[0], "http://x")
  assert.equal(first.pathname, "/api/companies/c%201/inventory/kardex")
  assert.deepEqual([...first.searchParams.keys()].sort(), ["page", "size"])

  const second = new URL(calls[1], "http://x")
  assert.equal(second.searchParams.get("productId"), "p1")
  assert.equal(second.searchParams.get("from"), "2026-01-01")
  assert.equal(second.searchParams.get("to"), "2026-01-31")
  assert.equal(second.searchParams.get("origin"), "MANUAL_ADJUSTMENT")
  assert.equal(second.searchParams.get("page"), "2")
})

test("coverage notice states the partial scope without promising dates", () => {
  assert.equal(
    KARDEX_COVERAGE_NOTICE,
    "Cobertura atual: ajustes manuais. Lançamentos com itens e NF-e serão adicionados quando essas integrações estiverem disponíveis.",
  )
})

test("Kardex values are formatted from backend text without recomputation", () => {
  assert.equal(formatKardexQuantity("1234.500"), "1.234,5")
  assert.equal(formatKardexQuantity("15.000"), "15")
  assert.equal(formatKardexQuantity("0.125"), "0,125")
  assert.equal(formatKardexQuantity(null), "")
  assert.equal(formatKardexCost("1.7244"), "R$ 1,7244")
  assert.equal(formatKardexCost("15.0000"), "R$ 15,00")
  assert.equal(kardexAdjustmentTypeLabel("COUNT"), "Inventário")
  assert.equal(kardexAdjustmentTypeLabel("INBOUND"), "Entrada")
  assert.equal(kardexAdjustmentTypeLabel("OUTBOUND"), "Saída")
})

test("Kardex queries live under inventory-adjustments so a new adjustment refreshes them", () => {
  const key = inventoryKardexQueryKey("c1", { productId: "", from: "", to: "", origin: "" }, 0)
  assert.deepEqual(key.slice(0, 3), ["inventory-adjustments", "c1", "kardex"])
})

test("Movimentações (kardex) is published for inventory readers", () => {
  const nav = read("components/layout/navigation.ts")
  const router = read("app/router/app-router.tsx")

  assert.match(nav, /id: "estMov",[\s\S]*?path: "\/inventory\/movements",[\s\S]*?permissions: \["INVENTORY_VIEW", "INVENTORY_MANAGE"\]/)
  assert.match(router, /path="\/inventory\/movements"/)
  assert.match(router, /<InventoryKardexPage \/>/)
})

test("Kardex page only presents backend balance, cost and summary", () => {
  const page = read("features/inventory/pages/inventory-kardex-page.tsx")
  const lib = read("features/inventory/lib/inventory-kardex.ts")

  assert.match(page, /KARDEX_COVERAGE_NOTICE/)
  assert.match(page, /row\.balanceAfter/)
  assert.match(page, /row\.unitCostApplied/)
  assert.match(page, /row\.averageCostAfter/)
  assert.match(page, /summary\.currentBalance/)
  assert.match(page, /summary\.currentAverageCost/)
  assert.match(page, /summary\.filteredInboundQuantity/)
  assert.match(page, /summary\.filteredOutboundQuantity/)
  assert.match(page, /data\?\.partial/)
  assert.match(page, /key=\{selectedCompany\?\.id \?\? "no-company"\}/)

  for (const source of [page, lib]) {
    assert.doesNotMatch(source, /Number\(|parseFloat\(|parseInt\(|\.reduce\(/)
  }
})

test("adjustment action on the Kardex reuses the official dialog for managers only", () => {
  const page = read("features/inventory/pages/inventory-kardex-page.tsx")

  assert.match(page, /<InventoryAdjustmentDialog/)
  assert.match(page, /canManage \? \(/)
  assert.match(page, /adjustmentOpen && companyId && canManage \?/)
})

test("Kardex keeps the previous page only while paging the same filters, never across products or periods", () => {
  const filtersA = { productId: "a", from: "", to: "", origin: "" }
  const previous = { partial: true, coverage: [], summary: null, items: [], page: 0, size: 50, totalItems: 0, totalPages: 1 }
  const queryFor = (filters, page) => ({ queryKey: inventoryKardexQueryKey("c1", filters, page) })

  assert.equal(kardexPlaceholder(filtersA, previous, queryFor(filtersA, 0)), previous)
  assert.equal(kardexPlaceholder({ ...filtersA }, previous, queryFor(filtersA, 3)), previous)
  assert.equal(kardexPlaceholder({ ...filtersA, productId: "b" }, previous, queryFor(filtersA, 0)), undefined)
  assert.equal(kardexPlaceholder({ ...filtersA, from: "2026-01-01" }, previous, queryFor(filtersA, 0)), undefined)
  assert.equal(kardexPlaceholder(filtersA, previous, undefined), undefined)
  assert.equal(kardexPlaceholder(filtersA, undefined, queryFor(filtersA, 0)), undefined)

  const page = read("features/inventory/pages/inventory-kardex-page.tsx")
  assert.match(page, /placeholderData: \(previous, previousQuery\) => kardexPlaceholder\(filters, previous, previousQuery\)/)
  assert.doesNotMatch(page, /placeholderData: \(previous\) => previous/)
})
