import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { moveOpportunityStage } from "../src/features/sales/api/sales-api.ts"

// #48: CRM — detalhe para leitura, mudança de etapa, confirmação, recuperação após conflito.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

function buttons(source) {
  for (const match of source.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
}

test("moving a stage sends the new stage with the current version", async () => {
  const calls = []
  globalThis.fetch = async (path, options) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    calls.push({ path, options })
    return Response.json({})
  }
  await moveOpportunityStage("c1", { id: "o1", version: 4 }, "Proposta")
  assert.equal(calls[0].path, "/api/companies/c1/opportunities/o1/stage")
  assert.equal(calls[0].options.method, "POST")
  assert.deepEqual(JSON.parse(calls[0].options.body), { stage: "Proposta", expectedVersion: 4 })
})

test("pipeline: detail for every reader, stage move for managers, confirmed won/lost, refresh on failure", () => {
  const page = read("features/sales/pages/sales-pipeline-page.tsx")
  // Detalhe fora do bloco de gestão; histórico de etapas exibido.
  assert.match(page, /onClick=\{\(\) => setDetailOf\(opportunity\)\}/)
  assert.doesNotMatch(page, /\{canManage \? <th>Ações<\/th> : null\}/)
  assert.match(page, /data\.stageHistory\.map/)
  assert.match(page, /moveOpportunityStage\(companyId, current, stage\)/)
  assert.match(page, /canManage && data\.status === "OPEN"/)
  // Ganhar/perder passam por confirmação.
  assert.match(page, /setPendingStatus\(\{ opportunity, next: "WON" \}\)/)
  assert.match(page, /setPendingStatus\(\{ opportunity, next: "LOST" \}\)/)
  assert.match(page, /<ConfirmDialog/)
  // Falha recarrega lista e detalhe; o detalhe de edição é por versão.
  assert.match(page, /onError: async \(\) => \{\s+setPendingStatus\(null\)[\s\S]*?await refreshOpportunities\(\)/)
  assert.match(page, /queryKey: \["sales-opportunity", companyId\]/)
  assert.match(page, /\["sales-opportunity", companyId, opportunity\?\.id, opportunity\?\.version\]/)
  // Etapa filtra só depois da pausa na digitação.
  assert.match(page, /setStage\(stageText\.trim\(\)\), 350/)
  assert.doesNotMatch(page, /b-warn/)
  buttons(page)
})

test("follow-ups reload after a failed completion and keep Cancel locked while saving", () => {
  const page = read("features/sales/pages/sales-activities-page.tsx")
  assert.match(page, /onError: async \(\) => \{[\s\S]*?queryKey: \["sales-activities", companyId\]/)
  assert.match(page, /disabled=\{save\.isPending\} onClick=\{onClose\}/)
  assert.doesNotMatch(page, /b-warn/)
  buttons(page)
})

test("portfolio restarts per company, debounces search and formats dates", () => {
  const page = read("features/sales/pages/sales-portfolio-page.tsx")
  assert.match(page, /<CompanyPortfolio key=\{selectedCompany\?\.id \?\? "no-company"\} \/>/)
  assert.match(page, /setSearch\(searchText\.trim\(\)\), 350/)
  assert.match(page, /formatIsoDate\(data\.asOf\)/)
  assert.match(page, /totalItems > partners\.data\.items\.length/)
  const indicators = read("features/sales/pages/sales-indicators-page.tsx")
  assert.doesNotMatch(indicators, /<td>\{month\.month\}<\/td>/)
})
