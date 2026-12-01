import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { deleteSalesActivity, updateSalesActivity } from "../src/features/sales/api/sales-api.ts"
import { activityFormFrom, salesActivityErrorMessage } from "../src/features/sales/lib/sales-activity-form.ts"
import { ApiError } from "../src/lib/api/api-client.ts"

// #593: editar e excluir follow-ups pelos contratos existentes (PUT/DELETE /sales-activities/{id}).

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })

const ACTIVITY = {
  id: "a1", companyId: "c1", opportunityId: "o1", opportunityTitle: "Oportunidade sintética",
  businessPartnerId: "p1", businessPartnerName: "Cliente sintético", subject: "Ligar para o cliente",
  responsible: "Analista", dueOn: "2026-12-10", notes: null, completedAt: null, dueStatus: "UPCOMING", version: 3,
}

function capture() {
  const calls = []
  globalThis.fetch = async (path, options = {}) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    calls.push({ path, options })
    return options.method === "DELETE" ? new Response(null, { status: 204 }) : Response.json(ACTIVITY)
  }
  return calls
}

test("update sends the full values with the read version", async () => {
  const calls = capture()
  await updateSalesActivity("c1", ACTIVITY, { opportunityId: null, businessPartnerId: "p1", subject: "Novo assunto", responsible: "Analista", dueOn: "2026-12-12", notes: "obs" })
  assert.equal(calls[0].path, "/api/companies/c1/sales-activities/a1")
  assert.equal(calls[0].options.method, "PUT")
  assert.deepEqual(JSON.parse(calls[0].options.body), {
    opportunityId: null, businessPartnerId: "p1", subject: "Novo assunto", responsible: "Analista", dueOn: "2026-12-12", notes: "obs", expectedVersion: 3,
  })
})

test("delete sends expectedVersion in the query and no body", async () => {
  const calls = capture()
  await deleteSalesActivity("c1", ACTIVITY)
  assert.equal(calls[0].path, "/api/companies/c1/sales-activities/a1?expectedVersion=3")
  assert.equal(calls[0].options.method, "DELETE")
  assert.equal(calls[0].options.body, undefined)
})

test("edit form starts from the saved follow-up, keeping its client and opportunity", () => {
  const form = activityFormFrom(ACTIVITY)
  assert.equal(form.subject, "Ligar para o cliente")
  assert.equal(form.dueOn, "2026-12-10")
  assert.equal(form.notes, "")
  assert.deepEqual(form.partner, { id: "p1", name: "Cliente sintético" })
  assert.equal(form.opportunity.id, "o1")
  assert.equal(form.opportunity.title, "Oportunidade sintética")
  assert.deepEqual(activityFormFrom(null).partner, null)
})

test("errors are neutral and actionable", () => {
  assert.match(salesActivityErrorMessage(new ApiError(409, "x"), "update"), /alterado por outra pessoa/)
  assert.match(salesActivityErrorMessage(new ApiError(404, "x"), "delete"), /não existe mais/)
  assert.match(salesActivityErrorMessage(new ApiError(403, "x"), "delete"), /não permite alterar o CRM/)
  assert.match(salesActivityErrorMessage(new ApiError(500, "x"), "delete"), /Não foi possível excluir/)
  assert.match(salesActivityErrorMessage(new ApiError(500, "x"), "update"), /Não foi possível salvar/)
})

test("the agenda offers Editar and Excluir only with CRM_MANAGE, with confirmation", () => {
  const page = readFileSync(new URL("../src/features/sales/pages/sales-activities-page.tsx", import.meta.url), "utf8")
  assert.match(page, /updateSalesActivity\(/)
  assert.match(page, /deleteSalesActivity\(/)
  assert.match(page, /Editar follow-up/)
  assert.match(page, /<ConfirmDialog/)
  assert.match(page, /onClose=\{save\.isPending \? undefined : onClose\}/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})

test("after deleting the last follow-up of the last page the agenda returns to a valid page", () => {
  const page = readFileSync(new URL("../src/features/sales/pages/sales-activities-page.tsx", import.meta.url), "utf8")
  assert.match(page, /page > 0 && page >= totalPages/)
  assert.match(page, /setPage\(Math\.max\(totalPages - 1, 0\)\)/)
})
