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
