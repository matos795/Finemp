import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  generateBillingOccurrences,
  getBillingOccurrences,
} from "../src/features/contracts/api/contracts-api.ts"
import {
  billingPeriodLabel,
  formatCompetence,
  generationConfirmation,
  generationResultMessage,
} from "../src/features/contracts/lib/billing.ts"
import {
  findNavigationByPath,
  navigationModules,
} from "../src/components/layout/navigation.ts"

// #383: Faturamento do mês com ocorrências de cobrança persistidas.

const originalFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

function report(overrides = {}) {
  return {
    competence: "2026-11",
    generatedIncome: "0.00",
    generatedExpense: "0.00",
    pendingIncome: "0.00",
    pendingExpense: "0.00",
    pendingThroughCompetence: 0,
    pendingBeforeCompetence: 0,
    contracts: { items: [], page: 0, size: 50, totalItems: 0, totalPages: 0 },
    ...overrides,
  }
}

test("Faturamento do mês is published with contract permissions", () => {
  const router = read("app/router/app-router.tsx")
  const item = findNavigationByPath(navigationModules, "/clients/monthly-billing").item

  assert.equal(item.id, "fatMes")
  assert.deepEqual(item.permissions, ["CONTRACT_VIEW", "CONTRACT_MANAGE"])
  assert.match(router, /path="\/clients\/monthly-billing"[\s\S]*?<MonthlyContractBillingPage/)
})

test("report and generation keep company and competence explicit", async () => {
  const calls = []
  globalThis.fetch = async (path, options) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    calls.push({ path, options })
    return Response.json(calls.length === 1 ? report() : { targetCompetence: "2026-11", created: 2, createdBeforeTarget: 1 })
  }

  await getBillingOccurrences("company-1", "2026-11", 0)
  const result = await generateBillingOccurrences("company-1", "2026-11")

  assert.equal(calls[0].path, "/api/companies/company-1/contracts/billing-occurrences?competence=2026-11&page=0&size=50")
  assert.equal(calls[1].path, "/api/companies/company-1/contracts/billing-occurrences/generations")
  assert.equal(calls[1].options.method, "POST")
  assert.deepEqual(JSON.parse(calls[1].options.body), { targetCompetence: "2026-11" })
  assert.equal(result.created, 2)
})

test("labels and confirmation explain periodicity, backlog and frozen amounts", () => {
  assert.deepEqual(Object.values(billingPeriodLabel), ["Mensal", "Bimestral", "Trimestral", "Semestral", "Anual"])
  assert.equal(formatCompetence("2026-02"), "02/2026")

  const withBacklog = generationConfirmation(report({ pendingThroughCompetence: 5, pendingBeforeCompetence: 3 }))
  assert.match(withBacklog, /^Serão geradas 5 ocorrências de cobrança até 11\/2026, incluindo 3 de competências anteriores/)
  assert.match(withBacklog, /reajustes futuros do contrato não alteram/)
  assert.equal(
    generationConfirmation(report({ pendingThroughCompetence: 1 })).split(".")[0],
    "Serão geradas 1 ocorrência de cobrança até 11/2026",
  )

  assert.equal(generationResultMessage(0, "2026-11"), "Nenhuma ocorrência nova: tudo até 11/2026 já estava gerado.")
  assert.equal(generationResultMessage(3, "2026-11"), "3 ocorrências geradas até 11/2026.")
})

test("the screen generates only with permission, after the current competence loads, and refreshes", () => {
  const page = read("features/contracts/pages/monthly-contract-billing-page.tsx")
  assert.match(page, /hasPermission\("CONTRACT_MANAGE"\)/)
  assert.match(page, /\{canGenerate \? \(/)
  assert.match(page, /!report\.isPlaceholderData && data\.competence === competence/)
  assert.match(page, /disabled=\{!current \|\| current\.pendingThroughCompetence === 0/)
  assert.match(page, /<ConfirmDialog/)
  assert.match(page, /invalidateQueries\(\{ queryKey: \["billing-occurrences", companyId\] \}\)/)
  assert.doesNotMatch(page, /parseFloat|Number\(line|reduce\(/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})

test("contract form sends the homologated period and due month", () => {
  const page = read("features/contracts/pages/contracts-page.tsx")
  assert.match(page, /id="contractPeriod"/)
  assert.match(page, /id="contractDueMonth"/)
  assert.match(page, /billingPeriodMonths,\n\s+dueNextMonth,\n\s+\}/)
  assert.doesNotMatch(page, /Valor mensal/)
})
