import test from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  INVENTORY_PRODUCT_IMPORT_HEADERS,
  INVENTORY_PRODUCT_IMPORT_TEMPLATE,
  parseInventoryProductImportCsv,
} from "../src/features/inventory/lib/inventory-product-import.ts"

const source = (path) =>
  readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")

test("inventory product template keeps the exact migration columns", () => {
  assert.deepEqual(INVENTORY_PRODUCT_IMPORT_HEADERS, [
    "sku",
    "description",
    "unit",
    "salePrice",
    "minimumQuantity",
    "ncm",
    "ean",
    "initialStockQuantity",
    "initialStockUnitCost",
    "initialStockDate",
  ])
  assert.equal(
    INVENTORY_PRODUCT_IMPORT_TEMPLATE,
    INVENTORY_PRODUCT_IMPORT_HEADERS.join(";") + "\r\n",
  )
})

test("inventory product CSV preserves exact decimal strings", () => {
  const csv =
    INVENTORY_PRODUCT_IMPORT_TEMPLATE +
    'SKU-1;"Produto; especial";UN;12345678901234567.89;0.125;;;5.250;12.3456;2026-07-01\r\n'

  assert.deepEqual(parseInventoryProductImportCsv(csv), [{
    sku: "SKU-1",
    description: "Produto; especial",
    unit: "UN",
    salePrice: "12345678901234567.89",
    minimumQuantity: "0.125",
    ncm: undefined,
    ean: undefined,
    initialStockQuantity: "5.250",
    initialStockUnitCost: "12.3456",
    initialStockDate: "2026-07-01",
  }])
})

test("inventory import rejects quotes embedded in unquoted identifiers", () => {
  assert.throws(
    () => parseInventoryProductImportCsv(
      INVENTORY_PRODUCT_IMPORT_TEMPLATE +
      'AB"CD";Produto;UN;10.00;0;;;;;\r\n',
    ),
    /aspas no meio/,
  )
  assert.throws(
    () => parseInventoryProductImportCsv(
      INVENTORY_PRODUCT_IMPORT_TEMPLATE +
      '"SKU-1"x;Produto;UN;10.00;0;;;;;\r\n',
    ),
    /conteúdo após aspas/,
  )
})

test("inventory import rejects a changed header and malformed rows", () => {
  assert.throws(
    () => parseInventoryProductImportCsv("sku;description\r\nA;B\r\n"),
    /Cabeçalho diferente/,
  )
  assert.throws(
    () => parseInventoryProductImportCsv(
      INVENTORY_PRODUCT_IMPORT_TEMPLATE + "A;Produto;UN\r\n",
    ),
    /quantidade de colunas/,
  )
})

test("inventory import UI delegates preview and apply to the backend", () => {
  const dialog = source("features/inventory/components/inventory-product-import-dialog.tsx")
  const api = source("features/inventory/api/inventory-products-api.ts")
  const page = source("features/inventory/pages/inventory-products-page.tsx")

  assert.match(dialog, /previewInventoryProductImport\(companyId, values\)/)
  assert.match(dialog, /applyInventoryProductImport\(companyId, rows\)/)
  assert.match(dialog, /generationRef/)
  assert.match(dialog, /preview\.invalid === 0/)
  assert.match(dialog, /preview\.ready > 0/)
  assert.match(dialog, /id="inventoryProductImportFile"[\s\S]*?disabled=\{applyMutation\.isPending\}/)
  assert.match(dialog, /disabled=\{applyMutation\.isPending\}[\s\S]*?Cancelar/)
  assert.match(dialog, /inventoryAdjustmentInvalidationKeys\(companyId\)/)
  assert.doesNotMatch(dialog, /Number\(|parseFloat\(|parseInt\(/)

  assert.match(api, /inventory\/products[\s\S]*?\/import\/preview/)
  assert.match(api, /inventory\/products[\s\S]*?\/import\/apply/)
  assert.match(api, /JSON\.stringify\(\{ rows \}\)/)

  assert.match(page, /hasPermission\("INVENTORY_MANAGE"\)/)
  assert.match(page, />\s*Importar CSV\s*</)
  assert.match(page, /InventoryProductImportDialog/)
  assert.match(page, /key=\{companyId\}/)
})

test("inventory import explains create-only SKU and complete initial stock", () => {
  const dialog = source("features/inventory/components/inventory-product-import-dialog.tsx")

  assert.match(dialog, /SKU existente nunca é sobrescrito/)
  assert.match(dialog, /SKU é obrigatório somente nesta importação/)
  assert.match(dialog, /quantidade, custo unitário e data/)
  assert.match(dialog, /SKU duplicado no arquivo/)
})
