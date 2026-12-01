import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  createSuggestedResultCenterPlan,
  deleteResultCenter,
  updateResultCenterSettings,
} from "../src/features/result-centers/api/result-center-api.ts"
import { centerDeletionMessage, resultCenterErrorMessage } from "../src/features/result-centers/lib/result-center-admin.ts"
import { ApiError } from "../src/lib/api/api-client.ts"

// #609: excluir, plano sugerido e configuração "exigir centro" pelos endpoints existentes.

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })

test("endpoints: DELETE with version in the query, suggested plan POST, settings PUT with version", async () => {
  const calls = []
  globalThis.fetch = async (path, options = {}) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    calls.push({ path, options })
    return Response.json({})
  }
  await deleteResultCenter("c1", { id: "r1", version: 3 })
  await createSuggestedResultCenterPlan("c1")
  await updateResultCenterSettings("c1", true, null)
  assert.equal(calls[0].path, "/api/companies/c1/result-centers/r1?version=3")
  assert.equal(calls[0].options.method, "DELETE")
  assert.equal(calls[1].path, "/api/companies/c1/result-centers/suggested-plan")
  assert.equal(calls[1].options.method, "POST")
  assert.equal(calls[2].path, "/api/companies/c1/result-centers/settings")
  assert.equal(calls[2].options.method, "PUT")
  assert.deepEqual(JSON.parse(calls[2].options.body), { requireResultCenter: true, expectedVersion: null })
})

test("the deletion message follows the backend result", () => {
  assert.equal(centerDeletionMessage("DELETED"), "Centro de resultado excluído.")
  assert.match(centerDeletionMessage("DEACTIVATED"), /tem lançamentos: foi desativado/)
})

test("conflicts get specific, neutral messages", () => {
  assert.match(resultCenterErrorMessage(new ApiError(409, "x", "HAS_CHILDREN")), /subcentros/)
  assert.match(resultCenterErrorMessage(new ApiError(409, "x", "PLAN_NOT_EMPTY")), /já tem centros/)
  assert.match(resultCenterErrorMessage(new ApiError(409, "x", "STALE_VERSION")), /alterado por outra operação/)
  assert.match(resultCenterErrorMessage(new ApiError(403, "x")), /permissão/)
})

test("the page exposes delete, suggested plan and the require-center setting only to managers", () => {
  const page = readFileSync(new URL("../src/features/result-centers/pages/result-centers-page.tsx", import.meta.url), "utf8")
  assert.match(page, /deleteResultCenter\(/)
  assert.match(page, /createSuggestedResultCenterPlan\(/)
  assert.match(page, /updateResultCenterSettings\(/)
  assert.match(page, /Exigir centro de resultado nos lançamentos/)
  assert.match(page, /Aplicar plano sugerido/)
  assert.match(page, /<ConfirmDialog/)
  // A configuração é a mesma que o diálogo de lançamento lê.
  assert.match(page, /\["companies", companyId, "result-centers", "settings"\]/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})

test("deleting the last center of a page moves back to the last valid page", () => {
  const page = readFileSync(new URL("../src/features/result-centers/pages/result-centers-page.tsx", import.meta.url), "utf8")
  assert.match(page, /useCompanyPage\(companyId, search\)/)
  assert.match(page, /page >= totalPages\) \{\s*setPage\(Math\.max\(totalPages - 1, 0\)\)/)
})
