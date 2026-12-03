import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  getWorkingCapitalSettings,
  updateWorkingCapitalSettings,
} from "../src/features/reports/api/reports-api.ts"
import {
  buildInventoryDaysUpdate,
  inventoryDaysSourceLabel,
  parseInventoryDaysInput,
} from "../src/features/reports/lib/working-capital-settings.ts"

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

test("PME da empresa: inteiro de 0 a 3650 dias, vazio = não configurado, sem coerção silenciosa", () => {
  assert.deepEqual(parseInventoryDaysInput(""), { ok: true, value: null })
  assert.deepEqual(parseInventoryDaysInput("   "), { ok: true, value: null })
  assert.deepEqual(parseInventoryDaysInput("0"), { ok: true, value: 0 })
  assert.deepEqual(parseInventoryDaysInput(" 45 "), { ok: true, value: 45 })
  assert.deepEqual(parseInventoryDaysInput("3650"), { ok: true, value: 3650 })
  for (const invalid of ["3651", "-1", "12,5", "12.5", "1e2", "abc", "10 dias", "00001"]) {
    assert.deepEqual(parseInventoryDaysInput(invalid), { ok: false }, invalid)
  }
})

test("salvar o PME preserva o estoque informado e envia a versão esperada", () => {
  assert.deepEqual(
    buildInventoryDaysUpdate(
      { companyId: "c", inventoryDays: 10, informedInventoryAmount: "1234.50", version: 3 },
      30,
    ),
    { inventoryDays: 30, informedInventoryAmount: "1234.50", expectedVersion: 3 },
  )
  assert.deepEqual(
    buildInventoryDaysUpdate(
      { companyId: "c", inventoryDays: null, informedInventoryAmount: null, version: null },
      null,
    ),
    { inventoryDays: null, informedInventoryAmount: null, expectedVersion: null },
  )
})

test("origem do PME exibida a partir do backend", () => {
  assert.equal(inventoryDaysSourceLabel("REQUEST"), "Simulação desta consulta")
  assert.equal(inventoryDaysSourceLabel("SETTINGS"), "Configurado para a empresa")
  assert.equal(inventoryDaysSourceLabel("NONE"), "Não configurado")
})

test("API de configuração de capital de giro", async () => {
  const calls = []
  globalThis.fetch = async (path, options = {}) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    calls.push({ path, options })
    return Response.json({ companyId: "company-1", inventoryDays: 30, informedInventoryAmount: null, version: 0 })
  }
  await getWorkingCapitalSettings("company-1")
  await updateWorkingCapitalSettings("company-1", {
    inventoryDays: 30,
    informedInventoryAmount: null,
    expectedVersion: null,
  })
  assert.equal(calls[0].path, "/api/companies/company-1/financial-reports/working-capital-settings")
  assert.equal(calls[1].path, "/api/companies/company-1/financial-reports/working-capital-settings")
  assert.equal(calls[1].options.method, "PUT")
  assert.deepEqual(JSON.parse(calls[1].options.body), {
    inventoryDays: 30,
    informedInventoryAmount: null,
    expectedVersion: null,
  })
})

test("tela de ciclo lê e salva o PME da empresa somente com permissão de gestão", () => {
  const page = readFileSync(
    new URL("../src/features/reports/pages/working-capital-cycle-page.tsx", import.meta.url),
    "utf8",
  )
  assert.match(page, /getWorkingCapitalSettings/)
  assert.match(page, /updateWorkingCapitalSettings/)
  assert.match(page, /hasPermission\("FINANCIAL_ENTRY_MANAGE"\)/)
  assert.match(page, /buildInventoryDaysUpdate/)
  assert.match(page, /inventoryDaysSourceLabel\(data\.inventoryDaysSource\)/)
  assert.match(page, /STALE_VERSION/)
  assert.doesNotMatch(page, /não é salvo/)
})
