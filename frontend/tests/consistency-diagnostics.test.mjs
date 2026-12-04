import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"

const navigation = readFileSync(
  new URL("../src/components/layout/navigation.ts", import.meta.url),
  "utf8",
)
const router = readFileSync(
  new URL("../src/app/router/app-router.tsx", import.meta.url),
  "utf8",
)
const api = readFileSync(
  new URL("../src/features/reports/api/reports-api.ts", import.meta.url),
  "utf8",
)
const page = readFileSync(
  new URL("../src/features/reports/pages/consistency-diagnostics-page.tsx", import.meta.url),
  "utf8",
)

test("consistency route is available by any supported diagnostic capability", () => {
  assert.match(
    navigation,
    /id: "consist"[\s\S]*?path: "\/reports\/consistency"[\s\S]*?CONTRACT_VIEW[\s\S]*?BILLING_VIEW[\s\S]*?DEBT_VIEW[\s\S]*?INVENTORY_VIEW/,
  )
  assert.match(router, /path="\/reports\/consistency"/)
  assert.match(
    router,
    /path="\/reports\/consistency"[\s\S]*?<RequirePermission[\s\S]*?CONTRACT_VIEW[\s\S]*?BILLING_VIEW[\s\S]*?DEBT_VIEW[\s\S]*?INVENTORY_VIEW/,
  )
  assert.doesNotMatch(
    router,
    /path="\/reports\/consistency"[\s\S]*?<RequirePermissionGroups/,
  )
})

test("consistency diagnostics reads backend coverage and names inventory when executed", () => {
  assert.match(api, /getConsistencyDiagnostics[\s\S]*?\/diagnostics/)
  assert.match(api, /cache: "no-store"/)

  assert.match(page, /Cobertura parcial/)
  assert.match(page, /data\.coverage\.map\(coverageLabel\)/)
  assert.match(page, /DEBT_INSTALLMENT_LINKS/)
  assert.match(page, /Vínculos das parcelas de dívidas/)
  assert.match(page, /INVENTORY_MANUAL_ADJUSTMENTS/)
  assert.match(page, /Estoque — ajustes manuais/)
  assert.match(page, /somente as verificações que seu[\s\S]*acesso permitiu executar/)
  assert.match(page, /não altera nem corrige dados automaticamente/)
  assert.match(page, /occurrenceCount/)
  assert.match(page, /occurrenceIds/)
  assert.doesNotMatch(page, /reduce\(/)
  assert.doesNotMatch(page, /BigInt|BigNumber|parseFloat|Number\(/)
})

test("consistency page keeps unsupported domains outside coverage without claiming inventory is absent", () => {
  for (const label of ["NCG", "Balanço", "Bens"]) {
    assert.ok(page.includes(label), label)
  }
  assert.doesNotMatch(page, /NCG, Balanço, Estoque, Bens/)
})
