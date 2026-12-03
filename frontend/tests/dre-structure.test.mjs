import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  listDreCatalog,
  createDreClassification,
  updateDreClassification,
  setDreClassificationActive,
} from "../src/features/accounting-area/api/accounting-data-api.ts"
import { findAccountingScreenById } from "../src/features/accounting-area/lib/accounting-screens.ts"

const originalFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = originalFetch
})

test("DRE structure is an available accounting screen beside De-Para", () => {
  const screen = findAccountingScreenById("dreestr")
  assert.ok(screen)
  assert.equal(screen.label, "Estrutura da DRE")
  assert.equal(screen.path, "/contabilidade/central-de-fechamento/qualidade/estrutura-dre")
  assert.equal(screen.status, "available")

  const layout = readFileSync(
    new URL("../src/features/accounting-area/components/accounting-area-layout.tsx", import.meta.url),
    "utf8",
  )
  assert.match(layout, /current\.screen\.id === "dreestr"/)
  assert.match(layout, /<DreStructureScreen/)
})

test("DRE catalog API is company-scoped and supports lifecycle with optimistic version", async () => {
  const calls = []
  globalThis.fetch = async (path, init = {}) => {
    calls.push({ path, init })
    if (path === "/api/auth/csrf") {
      return Response.json({ token: "test-csrf-token" })
    }
    return Response.json({
      id: "d1",
      dreClassification: "EBITDA",
      dreOpenClassification: "RECEITA BRUTA",
      ebitdaClassification: "SERVICOS",
      active: true,
      systemSeed: false,
      version: 1,
    })
  }

  await listDreCatalog("c1", true)
  await createDreClassification("c1", {
    dreClassification: "EBITDA",
    dreOpenClassification: "RECEITA BRUTA",
    ebitdaClassification: "SERVICOS",
  })
  await updateDreClassification("c1", "d1", {
    dreClassification: "EBITDA",
    dreOpenClassification: "RECEITA BRUTA",
    ebitdaClassification: "SERVICOS",
    expectedVersion: 3,
  })
  await setDreClassificationActive("c1", "d1", false, 4)

  assert.equal(calls[0].path, "/api/companies/c1/dre-classifications?active=true")
  assert.equal(calls[1].path, "/api/auth/csrf")
  assert.equal(calls[2].path, "/api/companies/c1/dre-classifications")
  assert.equal(calls[2].init.method, "POST")
  assert.equal(calls[3].path, "/api/auth/csrf")
  assert.equal(calls[4].path, "/api/companies/c1/dre-classifications/d1")
  assert.equal(calls[4].init.method, "PUT")
  assert.match(calls[4].init.body, /"expectedVersion":3/)
  assert.equal(calls[5].path, "/api/auth/csrf")
  assert.equal(calls[6].path, "/api/companies/c1/dre-classifications/d1/deactivate?expectedVersion=4")
  assert.equal(calls[6].init.method, "POST")
})

test("De-Para requests only active classifications and points empty catalog to maintenance", () => {
  const source = readFileSync(
    new URL("../src/features/accounting-area/pages/depara-screen.tsx", import.meta.url),
    "utf8",
  )
  assert.match(source, /listDreCatalog\(companyId as string, true\)/)
  assert.match(source, /Estrutura da DRE/)
  assert.match(source, /estrutura-dre/)
})

test("DRE structure screen edits the global catalog without per-company copies", () => {
  const source = readFileSync(
    new URL("../src/features/accounting-area/pages/dre-structure-screen.tsx", import.meta.url),
    "utf8",
  )
  assert.match(source, /Catálogo gerencial global da FINEMP/)
  assert.match(source, /createDreClassification/)
  assert.match(source, /updateDreClassification/)
  assert.match(source, /setDreClassificationActive/)
  assert.doesNotMatch(source, /accountKey/)
  assert.doesNotMatch(source, /Number\(|parseFloat|parseInt/)
})
