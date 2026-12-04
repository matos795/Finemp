import test from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  createClosingChecklistItem,
  deleteClosingChecklistItem,
  listClosingChecklist,
  updateClosingChecklistItem,
} from "../src/features/accounting-area/api/closing-checklist-api.ts"
import { findAccountingScreenById } from "../src/features/accounting-area/lib/accounting-screens.ts"

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("checklist is published as partial instead of staying Em breve", () => {
  const screen = findAccountingScreenById("checklist")
  assert.ok(screen)
  assert.equal(screen.status, "partial")

  const layout = read("features/accounting-area/components/accounting-area-layout.tsx")
  assert.match(layout, /current\.screen\.id === "checklist"/)
  assert.match(layout, /<ClosingChecklistScreen/)
})

test("checklist UI has dedicated VIEW/MANAGE permissions and does not auto-close the month", () => {
  const screen = read("features/accounting-area/pages/closing-checklist-screen.tsx")
  const auth = read("features/auth/types/auth.types.ts")
  const onboarding = read("features/platform-admin/components/official-user-onboarding-section.tsx")
  const admin = read("features/platform-admin/pages/platform-admin-page.tsx")

  for (const permission of ["CLOSING_CHECKLIST_VIEW", "CLOSING_CHECKLIST_MANAGE"]) {
    assert.match(auth, new RegExp(permission))
    assert.match(onboarding, new RegExp(permission))
    assert.match(admin, new RegExp(permission))
  }

  assert.match(screen, /permissions\.includes\("CLOSING_CHECKLIST_VIEW"\)/)
  assert.match(screen, /permissions\.includes\("CLOSING_CHECKLIST_MANAGE"\)/)
  assert.match(screen, /Concluir todos os itens não fecha\s+automaticamente a competência/)
  assert.match(screen, /#874/)
  assert.doesNotMatch(screen, /closePeriod|financial-periods.*closures|fechar competência/i)
})

test("checklist API keeps competence explicit and optimistic version on mutations", async () => {
  const calls = []
  globalThis.fetch = async (url, options = {}) => {
    if (url === "/api/auth/csrf") {
      return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    }

    calls.push({ url: String(url), method: options.method ?? "GET", body: options.body ?? null })

    if ((options.method ?? "GET") === "DELETE") {
      return new Response(null, { status: 204 })
    }

    return Response.json({
      id: "i1",
      competence: "2026-12",
      title: "Conferir bancos",
      status: "PENDING",
      responsible: null,
      notes: null,
      version: 0,
      createdAt: "2026-12-01T00:00:00Z",
      updatedAt: "2026-12-01T00:00:00Z",
    })
  }

  await listClosingChecklist("c1", "2026-12")
  await createClosingChecklistItem("c1", {
    competence: "2026-12",
    title: "Conferir bancos",
    responsible: null,
    notes: null,
  })
  await updateClosingChecklistItem("c1", "i1", {
    title: "Conferir bancos",
    status: "DONE",
    responsible: "Equipe",
    notes: null,
    expectedVersion: 3,
  })
  await deleteClosingChecklistItem("c1", "i1", 4)

  assert.equal(calls[0].url, "/api/companies/c1/closing-checklist?competence=2026-12")
  assert.equal(calls[1].method, "POST")
  assert.deepEqual(JSON.parse(calls[1].body), {
    competence: "2026-12",
    title: "Conferir bancos",
    responsible: null,
    notes: null,
  })
  assert.equal(calls[2].method, "PUT")
  assert.equal(JSON.parse(calls[2].body).expectedVersion, 3)
  assert.equal(calls[3].method, "DELETE")
  assert.equal(calls[3].url, "/api/companies/c1/closing-checklist/i1?expectedVersion=4")
})


test("stale edit reloads the current item before allowing another save", () => {
  const screen = read("features/accounting-area/pages/closing-checklist-screen.tsx")
  assert.match(screen, /error instanceof ApiError && error\.status === 409 && editing/)
  assert.match(screen, /const refreshed = await query\.refetch\(\)/)
  assert.match(screen, /setEditing\(current\)/)
  assert.match(screen, /dados atuais foram recarregados; revise e salve novamente/)
})
