import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { unreconcileStatementItem } from "../src/features/statements/api/statements-api.ts"

// #698: desconciliar remove só o vínculo; lançamento e baixa ficam como estão (#197).

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })

const COMPANY = "c0000000-0000-4000-8000-000000000001"
const STATEMENT = "s0000000-0000-4000-8000-000000000001"
const ENTRY = "e0000000-0000-4000-8000-000000000001"
const KEY = "k0000000-0000-4000-8000-000000000001"

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("unreconcile posts the statement version and the linked entry with an idempotency key", async () => {
  const calls = []
  globalThis.fetch = async (path, options = {}) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    calls.push({ path, options })
    return Response.json({ companyId: COMPANY, itemId: STATEMENT, entryId: ENTRY, commandId: KEY, itemVersion: 5, entryVersion: 1, auditEventId: "a" })
  }

  const receipt = await unreconcileStatementItem(COMPANY, STATEMENT, 4, ENTRY, KEY)

  assert.equal(calls[0].path, `/api/companies/${COMPANY}/statement-items/${STATEMENT}/unreconcile`)
  assert.equal(calls[0].options.method, "POST")
  assert.equal(new Headers(calls[0].options.headers).get("Idempotency-Key"), KEY)
  // Nada além do vínculo: nenhum dado de baixa, estorno ou valor.
  assert.deepEqual(JSON.parse(calls[0].options.body), { expectedStatementVersion: 4, entryId: ENTRY })
  assert.equal(receipt.itemVersion, 5)
})

test("Desconciliar appears only on reconciled items for managers and always asks for confirmation", () => {
  const table = read("features/statements/components/statement-items-table.tsx")
  assert.match(table, /item\.status === "RECONCILED" && canManage && item\.linkedEntryId \? \(\s*<UnreconcileStatementButton/)

  const button = read("features/statements/components/unreconcile-statement-button.tsx")
  assert.match(button, /onClick=\{\(\) => setConfirming\(true\)\}/)
  assert.match(button, /<ConfirmDialog/)
  assert.match(button, /onConfirm=\{\(\) => unreconcile\.mutate\(\)\}/)
  // A mutação só roda pela confirmação.
  assert.equal([...button.matchAll(/unreconcile\.mutate\(/g)].length, 1)
  // Sem estorno nem nenhuma chamada financeira.
  assert.doesNotMatch(button, /reverse|settlement|refreshCompanyFinancialData/i)
})

test("the confirmation says the movement goes back to pending and the entry and settlement stay as they are", () => {
  const source = read("features/statements/lib/statement-unreconcile.ts")
  const confirmation = source.slice(source.indexOf("UNRECONCILE_CONFIRMATION"), source.indexOf("export function"))
  assert.match(confirmation, /volta para Pendentes/)
  assert.match(confirmation, /lançamento e a baixa continuam exatamente como estão/)
  assert.match(confirmation, /nada é estornado e os saldos não mudam/)
  assert.match(source, /"FINANCIAL_PERIOD_CLOSED"/)
  assert.match(source, /code === "STALE_VERSION" \|\| code === "INVALID_STATE"/)
  assert.match(source, /case 403:/)
  assert.match(read("features/statements/components/unreconcile-statement-button.tsx"), /message=\{UNRECONCILE_CONFIRMATION\}/)
  assert.match(source, /export function describeUnreconcileError/)
})

test("after success the list, tab counts and suggestions refresh without reload, and the page clamps", () => {
  const button = read("features/statements/components/unreconcile-statement-button.tsx")
  assert.match(button, /queryKey: statementItemsQueryKey\(companyId, item\.bankAccountId\)/)
  assert.match(button, /queryKey: statementCandidatesQueryKey\(companyId\)/)
  // Mesma chave para repetir a mesma versão após falha (idempotência).
  assert.match(button, /keyForVersion\.current\?\.version !== item\.version/)
  const page = read("features/statements/pages/statements-page.tsx")
  assert.match(page, /status === "PENDING" \|\| status === "IGNORED" \|\| status === "RECONCILED"/)
})

test("the /statements guided tutorial points at the new action", () => {
  const registry = read("features/help/tutorials/tutorial-registry.ts")
  assert.match(registry, /target: "statement-unreconcile"/)
  assert.match(read("features/statements/components/unreconcile-statement-button.tsx"), /data-tutorial-id="statement-unreconcile"/)
})

test("confirmation text wraps even when opened from a nowrap table cell", () => {
  assert.match(read("components/finemp/confirm-dialog.tsx"), /className="modal"[\s\S]*?style=\{\{ whiteSpace: "normal" \}\}/)
})
