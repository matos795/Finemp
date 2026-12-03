import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { restoreIgnoredStatementItem } from "../src/features/statements/api/statements-api.ts"

// #670: voltar para pendente um movimento ignorado.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("restore posts to ignore-reversals with the idempotency key and the current version", async () => {
  const calls = []
  globalThis.fetch = async (path, init) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-CSRF-TOKEN", token: "t" })
    calls.push({ path, init })
    return Response.json({ companyId: "c1", itemId: "s1", commandId: "k", version: 3, auditEventId: "a" })
  }
  await restoreIgnoredStatementItem("c1", "s1", 2, "key-1")
  assert.equal(calls[0].path, "/api/companies/c1/statement-items/s1/ignore-reversals")
  assert.equal(calls[0].init.method, "POST")
  assert.equal(new Headers(calls[0].init.headers).get("Idempotency-Key"), "key-1")
  assert.deepEqual(JSON.parse(calls[0].init.body), { expectedVersion: 2 })
})

test("ignored items get a working restore button; reconciled ones no longer show a dead 'Desfazer'", () => {
  const table = read("features/statements/components/statement-items-table.tsx")
  assert.match(table, /item\.status === "IGNORED" \? \(\s*<RestoreStatementButton/)
  assert.doesNotMatch(table, /ainda não existe na API/)
  assert.doesNotMatch(table, />\s*Desfazer\s*</)
  // Restaurar o último item ignorado da página volta para a página anterior.
  const page = read("features/statements/pages/statements-page.tsx")
  assert.match(page, /\(status === "PENDING" \|\| status === "IGNORED" \|\| status === "RECONCILED"\) &&/)
  const button = read("features/statements/components/restore-statement-button.tsx")
  assert.match(button, /restoreIgnoredStatementItem\(/)
  assert.match(button, /keyForVersion\.current\.key/)
  assert.match(button, /invalidateQueries/)
  for (const source of [table, button]) {
    for (const match of source.matchAll(/<button\b[\s\S]*?>/g)) {
      assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
    }
  }
})
