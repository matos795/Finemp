import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  createInventoryProduct,
  deactivateInventoryProduct,
  listInventoryProducts,
  updateInventoryProduct,
} from "../src/features/inventory/api/inventory-products-api.ts"

const originalFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("inventory product API keeps exact decimals and optimistic version", async () => {
  const calls = []
  globalThis.fetch = async (path, init = {}) => {
    if (path === "/api/auth/csrf") {
      return Response.json({ headerName: "X-CSRF-TOKEN", token: "csrf" })
    }

    calls.push({ path, method: init.method ?? "GET", body: init.body })
    return Response.json({
      id: "p1",
      sku: "SKU-1",
      description: "Produto",
      unit: "UN",
      salePrice: "12.50",
      minimumQuantity: "3.000",
      ncm: null,
      ean: null,
      active: true,
      version: 4,
      items: [],
      page: 0,
      size: 50,
      totalItems: 0,
      totalPages: 0,
    })
  }

  const values = {
    sku: "SKU-1",
    description: "Produto",
    unit: "UN",
    salePrice: "12.50",
    minimumQuantity: "3.000",
    ncm: null,
    ean: null,
  }

  await listInventoryProducts("c1", { search: " produto ", active: "true" }, 0)
  await createInventoryProduct("c1", values)
  await updateInventoryProduct("c1", { id: "p1", ...values, active: true, version: 4 }, values)
  await deactivateInventoryProduct("c1", { id: "p1", ...values, active: true, version: 4 })

  const list = new URL(calls[0].path, "http://x")
  assert.equal(list.pathname, "/api/companies/c1/inventory/products")
  assert.equal(list.searchParams.get("search"), "produto")
  assert.equal(list.searchParams.get("active"), "true")

  assert.deepEqual(JSON.parse(calls[1].body), { ...values, expectedVersion: null })
  assert.deepEqual(JSON.parse(calls[2].body), { ...values, expectedVersion: 4 })
  assert.match(calls[3].path, /\/p1\/deactivate\?expectedVersion=4$/)
})

test("inventory permissions are part of the frontend Company access contract", () => {
  const authTypes = read("features/auth/types/auth.types.ts")
  assert.match(authTypes, /"INVENTORY_VIEW"/)
  assert.match(authTypes, /"INVENTORY_MANAGE"/)
})

test("Produtos e saldos is published without inventing a current balance", () => {
  const page = read("features/inventory/pages/inventory-products-page.tsx")
  const nav = read("components/layout/navigation.ts")
  const router = read("app/router/app-router.tsx")

  assert.match(nav, /id: "estProd"[\s\S]*path: "\/inventory\/products"/)
  assert.match(nav, /INVENTORY_VIEW/)
  assert.match(nav, /INVENTORY_MANAGE/)
  assert.match(router, /path="\/inventory\/products"/)
  assert.match(router, /<InventoryProductsPage \/>/)

  assert.match(page, /Após o Kardex/)
  assert.match(page, /Saldo será disponibilizado quando o Kardex estiver publicado/)
  assert.doesNotMatch(page, /saldo[^\n]*\?\?\s*0/i)
  assert.doesNotMatch(page, /Number\([^)]*(minimumQuantity|salePrice)/)
  assert.match(page, /createInventoryProduct/)
  assert.match(page, /updateInventoryProduct/)
  assert.match(page, /deactivateInventoryProduct/)
})

test("initial stock is optional, exact text and only sent on create", async () => {
  const { buildInventoryInitialStock } = await import("../src/features/inventory/lib/inventory-initial-stock.ts")

  assert.deepEqual(buildInventoryInitialStock({ quantity: " ", unitCost: "", date: "2026-01-15" }), { ok: true, value: null })
  assert.deepEqual(
    buildInventoryInitialStock({ quantity: "1.500,5", unitCost: "2,3456", date: "2026-01-15" }),
    { ok: true, value: { quantity: "1500.5", unitCost: "2.3456", date: "2026-01-15" } },
  )

  const invalid = [
    { quantity: "10", unitCost: "", date: "2026-01-15" },
    { quantity: "", unitCost: "1", date: "2026-01-15" },
    { quantity: "0", unitCost: "1", date: "2026-01-15" },
    { quantity: "1", unitCost: "0,0000", date: "2026-01-15" },
    { quantity: "-1", unitCost: "1", date: "2026-01-15" },
    { quantity: "1,0001", unitCost: "1", date: "2026-01-15" },
    { quantity: "1", unitCost: "1,00001", date: "2026-01-15" },
    { quantity: "1", unitCost: "1", date: "" },
  ]
  for (const item of invalid) {
    const result = buildInventoryInitialStock(item)
    assert.equal(result.ok, false, JSON.stringify(item))
    assert.ok(result.message.length > 0)
  }
})

test("create sends initialStock only when informed; update never sends it", async () => {
  const calls = []
  globalThis.fetch = async (path, init = {}) => {
    if (path === "/api/auth/csrf") {
      return Response.json({ headerName: "X-CSRF-TOKEN", token: "csrf" })
    }
    calls.push(JSON.parse(init.body))
    return Response.json({ id: "p1", version: 0 }, { status: 201 })
  }
  const values = {
    sku: null, description: "Produto", unit: "UN", salePrice: "1.00", minimumQuantity: "0.000", ncm: null, ean: null,
  }
  const initialStock = { quantity: "10.5", unitCost: "2.3456", date: "2026-01-15" }

  await createInventoryProduct("c1", values)
  await createInventoryProduct("c1", values, initialStock)
  await updateInventoryProduct("c1", { id: "p1", ...values, active: true, version: 0 }, values)

  assert.equal("initialStock" in calls[0], false)
  assert.deepEqual(calls[1].initialStock, initialStock)
  assert.equal("initialStock" in calls[2], false)
})

test("product dialog offers initial stock only on create and never an editable balance", () => {
  const page = read("features/inventory/pages/inventory-products-page.tsx")

  assert.match(page, /!product \? \([\s\S]*Saldo inicial/)
  assert.match(page, /primeira movimentação de estoque/)
  assert.match(page, /buildInventoryInitialStock/)
  assert.match(page, /inventoryAdjustmentInvalidationKeys\(companyId\)/)
  assert.doesNotMatch(page, /id="inventory(Balance|Saldo)"/)
  assert.doesNotMatch(page, /Number\(|parseFloat\(/)
})
