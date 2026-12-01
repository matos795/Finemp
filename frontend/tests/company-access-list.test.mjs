import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { listCompanyAccessUsers, revokeCompanyAccess } from "../src/features/platform-admin/api/platform-admin-api.ts"
import { companyAccessErrorMessage } from "../src/features/platform-admin/lib/company-access.ts"
import { ApiError } from "../src/lib/api/api-client.ts"

// #605: listar e revogar acesso por empresa pelos endpoints existentes.

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })

test("list and revoke use the official company access endpoints", async () => {
  const calls = []
  globalThis.fetch = async (path, options = {}) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    calls.push({ path, options })
    return options.method === "DELETE" ? new Response(null, { status: 204 }) : Response.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 })
  }
  await listCompanyAccessUsers("f1", "c1", "co1", 2)
  await revokeCompanyAccess("f1", "c1", "co1", "u1")
  const list = new URL(calls[0].path, "http://x")
  assert.equal(list.pathname, "/api/admin/accounting-firms/f1/clients/c1/companies/co1/users")
  assert.equal(list.searchParams.get("page"), "2")
  assert.equal(list.searchParams.get("size"), "20")
  assert.equal(calls[1].path, "/api/admin/accounting-firms/f1/clients/c1/companies/co1/users/u1")
  assert.equal(calls[1].options.method, "DELETE")
})

test("errors are neutral", () => {
  assert.match(companyAccessErrorMessage(new ApiError(403, "x")), /permissão para administrar acessos/)
  assert.match(companyAccessErrorMessage(new ApiError(404, "x")), /não encontrada/)
  assert.match(companyAccessErrorMessage(new ApiError(500, "x")), /Não foi possível/)
})

test("Clientes FINEMP shows who can access each company and lets an admin revoke it", () => {
  const page = readFileSync(new URL("../src/features/platform-admin/pages/platform-clients-page.tsx", import.meta.url), "utf8")
  const panel = readFileSync(new URL("../src/features/platform-admin/components/company-access-panel.tsx", import.meta.url), "utf8")
  assert.match(page, /<CompanyAccessPanel/)
  assert.match(page, /Acessos/)
  assert.match(panel, /listCompanyAccessUsers\(/)
  assert.match(panel, /revokeCompanyAccess\(/)
  assert.match(panel, /<ConfirmDialog/)
  assert.match(panel, /Revogar acesso/)
  for (const source of [page, panel]) {
    for (const match of source.matchAll(/<button\b[\s\S]*?>/g)) {
      assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
    }
  }
})

test("the revocation confirmation states that only the explicit grant is removed", () => {
  const panel = readFileSync(new URL("../src/features/platform-admin/components/company-access-panel.tsx", import.meta.url), "utf8")
  assert.match(panel, /acesso explícito/)
  assert.match(panel, /administrador do sistema/)
  assert.doesNotMatch(panel, /deixa de ver os dados desta empresa na próxima requisição/)
})
