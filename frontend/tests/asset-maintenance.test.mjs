import test from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"

const page = readFileSync(
  new URL("../src/features/assets/pages/assets-page.tsx", import.meta.url),
  "utf8",
)
const dialog = readFileSync(
  new URL("../src/features/assets/components/asset-maintenance-dialog.tsx", import.meta.url),
  "utf8",
)
const api = readFileSync(
  new URL("../src/features/assets/api/assets-api.ts", import.meta.url),
  "utf8",
)
const types = readFileSync(
  new URL("../src/features/assets/types/asset-maintenance.types.ts", import.meta.url),
  "utf8",
)

test("assets expose maintenance history even when the viewer cannot manage", () => {
  assert.match(page, /Manutenções/)
  assert.match(page, /setMaintenanceAsset\(asset\)/)
  assert.match(page, /canManage=\{canManage\}/)
  assert.match(dialog, /\{canManage \? \(/)
  assert.match(dialog, /Registrar manutenção/)
})

test("maintenance API is asset scoped and uses optimistic versions", () => {
  assert.match(api, /assetsPath\(companyId\).*maintenances/s)
  assert.match(api, /method: "POST"/)
  assert.match(api, /method: "PUT"/)
  assert.match(types, /expectedVersion: number \| null/)
  assert.match(types, /expectedAssetVersion: number \| null/)
})

test("maintenance money remains exact text and is not recomputed in React", () => {
  assert.match(dialog, /parseMoneyInput\(amount\)/)
  assert.doesNotMatch(dialog, /parseFloat\(amount\)|Number\(amount\)/)
  assert.match(dialog, /formatExactCurrency\(maintenance\.amount\)/)
  assert.match(types, /amount: string \| null/)
})

test("odometer is vehicle-only and operational value is not a financial entry", () => {
  assert.match(dialog, /asset\.category === "VEHICLE"/)
  assert.match(dialog, /Number\.isSafeInteger\(km\)/)
  assert.match(dialog, /não cria despesa, contas a pagar nem efeito duplicado na DRE/)
  assert.doesNotMatch(dialog, /createFinancialEntry|FINANCIAL_ENTRY_MANAGE/)
})

test("marking the asset in maintenance sends the current asset version", () => {
  assert.match(dialog, /markAssetInMaintenance \? asset\.version : null/)
  assert.match(dialog, /Marcar o bem como Em manutenção/)
  assert.match(page, /getAsset\(companyId, maintenanceAsset\.id\)/)
})
