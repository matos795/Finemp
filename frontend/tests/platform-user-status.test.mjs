import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { setPlatformUserActive } from "../src/features/platform-admin/api/platform-admin-api.ts"
import { userStatusAction, userStatusErrorMessage } from "../src/features/platform-admin/lib/platform-user-status.ts"
import { ApiError } from "../src/lib/api/api-client.ts"

// #601: bloquear/reativar acesso pelo PATCH /api/admin/users/{id}/status existente.

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })

test("status change uses the official PATCH with only the active flag", async () => {
  const calls = []
  globalThis.fetch = async (path, options = {}) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    calls.push({ path, options })
    return Response.json({ id: "u1", name: "x", email: "x@example.invalid", active: false, invitationPending: false })
  }
  await setPlatformUserActive("u1", false)
  assert.equal(calls[0].path, "/api/admin/users/u1/status")
  assert.equal(calls[0].options.method, "PATCH")
  assert.equal(calls[0].options.body, "{\"active\":false}")
})

test("the action depends on the account state; nobody blocks their own session", () => {
  const user = (active, invitationPending) => ({ id: "u2", name: "Pessoa", email: "p@example.invalid", active, invitationPending })
  assert.equal(userStatusAction(user(true, false), "u1").label, "Bloquear acesso")
  assert.equal(userStatusAction(user(true, false), "u1").active, false)
  assert.equal(userStatusAction(user(false, false), "u1").label, "Reativar acesso")
  assert.equal(userStatusAction(user(false, false), "u1").active, true)
  // Convite pendente: a pessoa ainda precisa definir a senha.
  assert.equal(userStatusAction(user(false, true), "u1"), null)
  assert.equal(userStatusAction(user(true, false), "u2"), null)
})

test("backend conflicts get the message of the action that was attempted", () => {
  assert.match(userStatusErrorMessage(new ApiError(409, "x"), false), /último administrador/)
  assert.match(userStatusErrorMessage(new ApiError(409, "x"), true), /definir a própria senha/)
  assert.match(userStatusErrorMessage(new ApiError(403, "x"), false), /não pode alterar/)
  assert.match(userStatusErrorMessage(new ApiError(500, "x"), true), /Não foi possível/)
})

test("the user detail offers the action with confirmation and refreshes the list", () => {
  const page = readFileSync(new URL("../src/features/platform-admin/pages/platform-users-page.tsx", import.meta.url), "utf8")
  assert.match(page, /setPlatformUserActive\(/)
  assert.match(page, /userStatusAction\(selectedUser, currentUser\?\.id/)
  assert.match(page, /<ConfirmDialog/)
  assert.match(page, /invalidateQueries\(\{ queryKey: \["platform-users"\] \}\)/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})
