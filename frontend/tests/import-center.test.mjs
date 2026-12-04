import test from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { getCompanyImplementationSignals } from "../src/features/import-center/api/implementation-signals-api.ts"

const page = readFileSync(
  new URL("../src/features/import-center/pages/import-center-page.tsx", import.meta.url),
  "utf8",
)
const navigation = readFileSync(
  new URL("../src/components/layout/navigation.ts", import.meta.url),
  "utf8",
)
const router = readFileSync(
  new URL("../src/app/router/app-router.tsx", import.meta.url),
  "utf8",
)

test("import center is a published route instead of a roadmap item", () => {
  assert.match(
    navigation,
    /id:\s*"impexp"[\s\S]*?label:\s*"Importação e exportação"[\s\S]*?path:\s*"\/imports"/,
  )
  assert.match(router, /path="\/imports" element={<ImportCenterPage \/>}/)
})

test("import center routes only to real domain-specific workflows", () => {
  assert.match(page, /Clientes e fornecedores/)
  assert.match(page, /\/business-partners/)
  assert.match(page, /Classificação Gestão \/ PlanoQ/)
  assert.match(page, /\/contabilidade\/central-de-fechamento\/qualidade\/de-para/)
  assert.match(page, /Razão analítico por arquivo/)
  assert.match(page, /base-contabil\/importar-razao/)
  assert.match(page, /Questor \/ Connector/)
  assert.match(page, /base-contabil\/sincronizacoes/)
  assert.match(page, /Contas financeiras/)
  assert.match(page, /Cadastro manual/)
  assert.match(page, /Categorias financeiras/)
  assert.match(page, /Produtos de estoque/)
  assert.match(page, /SKU já cadastrado não é sobrescrito/)
  assert.match(page, /NF-e\/XML continua fora deste fluxo/)
  assert.match(page, /Bens patrimoniais/)
  assert.match(page, /plaqueta já cadastrada não é sobrescrita/)
  assert.match(page, /Fornecedor e centro de resultado são ajustados depois/)
})

test("import center does not implement a generic file uploader", () => {
  assert.doesNotMatch(page, /type="file"/)
  assert.doesNotMatch(page, /FileReader|\.text\(\)|FormData/)
  assert.match(page, /Por que não existe um botão “Importar Excel” único\?/)
})

test("import center respects capability permissions before enabling links", () => {
  assert.match(page, /hasPermission\(permission\)/)
  assert.match(page, /canEnterAccountingArea\(organizationAccess\.data\)/)
  assert.match(page, /selectionForCompany\(/)
  assert.match(page, /accountingSelection !== null/)
  assert.match(page, /\?companyId=/)
  assert.match(page, /Sem acesso contábil a esta empresa/)
  assert.match(page, /disabled={!canOpen}/)
  assert.match(page, /BUSINESS_PARTNER_MANAGE/)
  assert.match(page, /ACCOUNTING_IMPORT_MANAGE/)
  assert.match(page, /QUESTOR_SYNC/)
  assert.match(page, /BANK_ACCOUNT_MANAGE/)
  assert.match(page, /INVENTORY_MANAGE/)
  assert.match(page, /ASSET_MANAGE/)
})


test("implementation signals are user/company scoped facts, not a universal readiness boolean", async () => {
  const calls = []
  globalThis.fetch = async (url) => {
    calls.push(String(url))
    return Response.json({
      bankAccounts: "AVAILABLE",
      financialCategories: "NONE",
      resultCenters: "NO_ACCESS",
      inventoryProducts: "NONE",
      assets: "NO_ACCESS",
    })
  }

  const signals = await getCompanyImplementationSignals("company-1")

  assert.deepEqual(calls, ["/api/companies/company-1/implementation/signals"])
  assert.equal(signals.bankAccounts, "AVAILABLE")
  assert.equal(signals.resultCenters, "NO_ACCESS")

  const api = readFileSync(
    new URL("../src/features/import-center/api/implementation-signals-api.ts", import.meta.url),
    "utf8",
  )
  assert.doesNotMatch(api, /ready\s*:/i)
  assert.match(page, /\["implementation-signals", user\.id, selectedCompany\?\.id/)
  assert.match(page, /Sem acesso para avaliar/)
  assert.match(page, /Obrigatório para Financeiro/)
  assert.match(page, /Quando aplicável/)
  assert.match(page, /não um status universal de pronta ou não pronta/)
  assert.doesNotMatch(page, /company\.ready|empresa pronta\s*[:=]/i)
})
