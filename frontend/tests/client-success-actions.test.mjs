import test from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  createClientSuccessAction,
  deleteClientSuccessAction,
  listClientSuccessActions,
  updateClientSuccessAction,
} from "../src/features/accounting-area/api/client-success-api.ts"
import { findAccountingScreenById } from "../src/features/accounting-area/lib/accounting-screens.ts"

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("Ata and client success action tracking are published with formal linkage", () => {
  const actions = findAccountingScreenById("sucesso")
  const ata = findAccountingScreenById("ata")
  assert.ok(actions)
  assert.ok(ata)
  assert.equal(actions.status, "available")
  assert.equal(ata.status, "available")

  const layout = read("features/accounting-area/components/accounting-area-layout.tsx")
  assert.match(layout, /current\.screen\.id === "ata"/)
  assert.match(layout, /<ClosingDecisionsScreen/)
  assert.match(layout, /current\.screen\.id === "sucesso"/)
  assert.match(layout, /<ClientSuccessActionsScreen/)
})

test("client success uses dedicated permissions and the accounting native dialog", () => {
  const page = read("features/accounting-area/pages/client-success-actions-screen.tsx")
  const auth = read("features/auth/types/auth.types.ts")
  const onboarding = read("features/platform-admin/components/official-user-onboarding-section.tsx")
  const admin = read("features/platform-admin/pages/platform-admin-page.tsx")

  for (const permission of ["CLIENT_SUCCESS_VIEW", "CLIENT_SUCCESS_MANAGE"]) {
    assert.match(auth, new RegExp(permission))
    assert.match(onboarding, new RegExp(permission))
    assert.match(admin, new RegExp(permission))
  }

  assert.match(page, /className="modal"/)
  assert.match(page, /className="dlg"/)
  assert.match(page, /className="filtgrid"/)
  assert.doesNotMatch(page, /<Modal|className="fg"|className="fl/)
  assert.match(page, /Contagens consolidadas no backend sobre todas as ações da empresa/)
})

test("client success API filters server-side and carries optimistic version", async () => {
  const calls = []
  globalThis.fetch = async (url, options = {}) => {
    if (url === "/api/auth/csrf") {
      return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    }
    calls.push({ url: String(url), method: options.method ?? "GET", body: options.body ?? null })

    if ((options.method ?? "GET") === "DELETE") {
      return new Response(null, { status: 204 })
    }
    if ((options.method ?? "GET") === "GET") {
      return Response.json({ items: [], page: 1, size: 50, totalItems: 0, totalPages: 0 })
    }
    return Response.json({
      id: "a1",
      title: "Ação",
      description: null,
      responsible: "Equipe",
      status: "OPEN",
      startOn: null,
      dueOn: null,
      completedAt: null,
      notes: null,
      version: 0,
      createdAt: "2026-12-01T00:00:00Z",
      updatedAt: "2026-12-01T00:00:00Z",
    })
  }

  await listClientSuccessActions("c1", {
    status: "IN_PROGRESS",
    responsible: "Equipe Fiscal",
    page: 1,
  })
  await createClientSuccessAction("c1", {
    title: "Ação",
    description: null,
    responsible: "Equipe",
    startOn: null,
    dueOn: null,
    notes: null,
    decisionId: null,
  })
  await updateClientSuccessAction("c1", "a1", {
    title: "Ação",
    description: null,
    responsible: "Equipe",
    status: "DONE",
    startOn: null,
    dueOn: null,
    notes: null,
    decisionId: null,
    expectedVersion: 7,
  })
  await deleteClientSuccessAction("c1", "a1", 8)

  assert.match(calls[0].url, /status=IN_PROGRESS/)
  assert.match(calls[0].url, /responsible=Equipe\+Fiscal/)
  assert.match(calls[0].url, /page=1/)
  assert.equal(calls[1].method, "POST")
  assert.equal(calls[2].method, "PUT")
  assert.equal(JSON.parse(calls[2].body).expectedVersion, 7)
  assert.equal(calls[3].method, "DELETE")
  assert.match(calls[3].url, /expectedVersion=8/)
})

test("first slice does not require competence or automatic checklist linkage", () => {
  const page = read("features/accounting-area/pages/client-success-actions-screen.tsx")
  const api = read("features/accounting-area/api/client-success-api.ts")

  assert.doesNotMatch(api, /competence/)
  assert.doesNotMatch(api, /closing-checklist/)
  assert.match(page, /não cria notificações nem vínculo automático com o checklist/)
  assert.match(page, /nascer de uma decisão registrada na Ata/)
  assert.match(page, /Decisão da Ata \(opcional\)/)
  assert.match(api, /client-success\/decisions/)
})


test("stale action edit reloads current data before another save", () => {
  const page = read("features/accounting-area/pages/client-success-actions-screen.tsx")
  assert.match(page, /error instanceof ApiError && error\.status === 409 && editing/)
  assert.match(page, /const refreshed = await query\.refetch\(\)/)
  assert.match(page, /setEditing\(current\)/)
  assert.match(page, /dados atuais foram recarregados; revise e salve novamente/)
})


test("filtered mutations clamp an empty last page", () => {
  const page = read("features/accounting-area/pages/client-success-actions-screen.tsx")
  assert.match(page, /function clampPage\(data: ClientSuccessActionPage \| undefined\)/)
  assert.match(page, /async function refetchAndClamp\(\)/)
  assert.match(page, /page >= nextTotalPages/)
  assert.match(page, /await refetchAndClamp\(\)/)
})


test("responsible summary comes from its own backend query, not the current page", () => {
  const page = read("features/accounting-area/pages/client-success-actions-screen.tsx")
  const api = read("features/accounting-area/api/client-success-api.ts")

  assert.match(api, /client-success\/actions\/summary/)
  assert.match(page, /getClientSuccessResponsibleSummary/)
  assert.match(page, /"client-success-actions",[\s\S]*companyId,[\s\S]*"summary"/)
  assert.match(page, /summaryQuery\.data\.map/)
  assert.doesNotMatch(page, /result\.items\.reduce/)
})
