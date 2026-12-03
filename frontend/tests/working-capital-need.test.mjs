import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { getWorkingCapital } from "../src/features/reports/api/reports-api.ts"
import {
  findNavigationByPath,
  navigationModules,
} from "../src/components/layout/navigation.ts"
import {
  FLEURIET_TYPES,
  buildInformedInventoryUpdate,
  fleurietType,
  inventorySourceLabel,
  parseInformedInventoryInput,
  unavailableReasonLabel,
} from "../src/features/reports/lib/working-capital-need.ts"

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

const read = (path) => readFileSync(new URL(path, import.meta.url), "utf8")

test("Capital de giro (NCG) sai de 'Em breve' com permissões de lançamentos e contas", () => {
  const item = findNavigationByPath(navigationModules, "/reports/working-capital").item
  assert.equal(item.id, "ncg")
  assert.deepEqual(item.permissionGroups, [
    ["FINANCIAL_ENTRY_VIEW", "FINANCIAL_ENTRY_MANAGE"],
    ["BANK_ACCOUNT_VIEW", "BANK_ACCOUNT_MANAGE"],
  ])
  assert.match(
    read("../src/app/router/app-router.tsx"),
    /path="\/reports\/working-capital"[\s\S]*?RequirePermissionGroups[\s\S]*?<WorkingCapitalPage/,
  )
})

test("API do capital de giro envia data-base e janela", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    calls.push(path)
    return Response.json({})
  }
  await getWorkingCapital("company-1", "2026-03-31", 3)
  assert.equal(
    calls[0],
    "/api/companies/company-1/financial-reports/working-capital?asOf=2026-03-31&baseMonths=3",
  )
})

test("tipos Fleuriet da referência, sem inventar tipo quando indisponível", () => {
  assert.deepEqual(
    Object.keys(FLEURIET_TYPES).map(Number),
    [1, 2, 3, 4, 5, 6],
  )
  assert.deepEqual(
    [1, 2, 3, 4, 5, 6].map((k) => FLEURIET_TYPES[k].label),
    ["Excelente", "Sólida", "Insatisfatória", "Péssima", "Muito ruim", "Alto risco"],
  )
  assert.equal(fleurietType(null), null)
  assert.equal(fleurietType(3).label, "Insatisfatória")
  assert.match(unavailableReasonLabel("DEBT_AGREEMENTS_WITHOUT_PAYMENT_STATUS"), /dívidas/i)
  assert.equal(inventorySourceLabel("INFORMED", 0, "0.00"), "valor informado")
  assert.equal(inventorySourceLabel("NONE", null, "0.00"), "não informado")
  assert.match(inventorySourceLabel("ESTIMATED", 20, "50.00"), /20 dias/)
})

test("estoque informado: vazio = não informado; zero e frações de centavo recusados", () => {
  assert.deepEqual(parseInformedInventoryInput(""), { ok: true, value: null })
  assert.deepEqual(parseInformedInventoryInput("1.234,56"), { ok: true, value: "1234.56" })
  assert.deepEqual(parseInformedInventoryInput("R$ 10"), { ok: true, value: "10" })
  for (const invalid of ["0", "0,00", "-5", "1,234", "abc"]) {
    assert.deepEqual(parseInformedInventoryInput(invalid), { ok: false }, invalid)
  }
  assert.deepEqual(
    buildInformedInventoryUpdate(
      { companyId: "c", inventoryDays: 20, informedInventoryAmount: null, version: 2 },
      "500.00",
    ),
    { inventoryDays: 20, informedInventoryAmount: "500.00", expectedVersion: 2 },
  )
})

test("tela de capital de giro só exibe o que o backend calculou", () => {
  const page = read("../src/features/reports/pages/working-capital-page.tsx")
  assert.match(page, /getWorkingCapital\(/)
  assert.match(page, /updateWorkingCapitalSettings/)
  assert.match(page, /hasPermission\("FINANCIAL_ENTRY_MANAGE"\)/)
  assert.match(page, /unavailableReasonLabel/)
  assert.doesNotMatch(page, /parseFloat|Number\(data|\.workingCapitalNeed\s*[-+*/]|\.receivables\s*[-+*/]/)
  assert.match(page, /BASE_MONTH_OPTIONS\.map/)
})

test("sinal de dedução e zero tratados como texto exato", async () => {
  const { isZeroDecimal, negateDecimal } = await import("../src/features/reports/lib/working-capital-need.ts")
  assert.equal(negateDecimal("1200.00"), "-1200.00")
  assert.equal(negateDecimal("-5.10"), "5.10")
  assert.equal(negateDecimal("0.00"), "0.00")
  assert.equal(isZeroDecimal("0.00"), true)
  assert.equal(isZeroDecimal("-0.00"), true)
  assert.equal(isZeroDecimal("0.01"), false)
})
