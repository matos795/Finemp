import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { deleteFinancialEntry } from "../src/features/financial-entries/api/financial-entries-api.ts"
import {
  canDeleteFinancialEntry,
  deletionConfirmation,
  deletionDoneMessage,
} from "../src/features/financial-entries/lib/financial-entry-deletion.ts"
import { describeFinancialEntryError } from "../src/features/financial-entries/lib/financial-entry-errors.ts"
import { ApiError } from "../src/lib/api/api-client.ts"

// #591: exclusão individual pelo contrato existente (financial-entry-deletion.md).

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })

const COMPANY = "c0000000-0000-4000-8000-000000000001"
const KEY = "k0000000-0000-4000-8000-000000000001"
const can = (...permissions) => (permission) => permissions.includes(permission)
const entry = (status, series = null, description = "Aluguel fictício", direction = "EXPENSE") => ({
  id: "e1",
  version: 6,
  status,
  series,
  values: { description, direction, dueDate: "2026-12-10" },
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("delete sends expectedVersion in the query, Idempotency-Key and CSRF, without a body", async () => {
  const calls = []
  globalThis.fetch = async (path, options = {}) => {
    calls.push({ path, options })
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    return Response.json({ companyId: COMPANY, commandId: KEY, entryId: "e1", action: "DELETED", version: 6, deletedEntries: [{ entryId: "e1", version: 6 }] })
  }

  const receipt = await deleteFinancialEntry(COMPANY, "e1", 6, KEY)

  const command = calls.find((call) => call.path !== "/api/auth/csrf")
  assert.equal(command.path, `/api/companies/${COMPANY}/financial-entries/e1?expectedVersion=6`)
  assert.equal(command.options.method, "DELETE")
  assert.equal(command.options.body, undefined)
  assert.equal(new Headers(command.options.headers).get("Idempotency-Key"), KEY)
  assert.equal(new Headers(command.options.headers).get("X-XSRF-TOKEN"), "t")
  assert.equal(receipt.action, "DELETED")
})

test("Excluir needs FINANCIAL_ENTRY_MANAGE; the backend decides the rest (paid entries included)", () => {
  const manage = can("FINANCIAL_ENTRY_MANAGE")
  for (const status of ["OPEN", "OVERDUE", "PAID"]) assert.equal(canDeleteFinancialEntry(entry(status), manage), true, status)
  assert.equal(canDeleteFinancialEntry(entry("OPEN"), can("FINANCIAL_ENTRY_VIEW")), false)
})

test("confirmation states the real effect: paid entries and later open installments", () => {
  const simple = deletionConfirmation(entry("OPEN"))
  assert.match(simple.title, /Excluir "Aluguel fictício"\?/)
  assert.match(simple.message, /não pode ser desfeita/i)
  assert.doesNotMatch(simple.message, /parcelas/)

  const paid = deletionConfirmation(entry("PAID"))
  assert.match(paid.message, /já foi pago/)
  const received = deletionConfirmation(entry("PAID", null, "Venda fictícia", "INCOME"))
  assert.match(received.message, /já foi recebido/)

  const installment = deletionConfirmation(entry("OPEN", { id: "s1", mode: "INSTALLMENTS", number: 2, quantity: 5 }))
  assert.match(installment.message, /parcela 2 de 5/)
  // O backend escolhe pelo vencimento atual, não pela posição da parcela.
  assert.match(installment.message, /em aberto com vencimento atual posterior a 10\/12\/2026/)
  assert.match(installment.message, /qualquer que seja o número da parcela/)
  assert.doesNotMatch(installment.message, /parcelas seguintes/)
  assert.equal(installment.confirmLabel, "Excluir")
})

test("the done message counts what the backend actually deleted", () => {
  assert.equal(deletionDoneMessage({ deletedEntries: [{ entryId: "e1", version: 6 }] }), "Lançamento excluído.")
  assert.equal(
    deletionDoneMessage({ deletedEntries: [{ entryId: "e1", version: 6 }, { entryId: "e2", version: 1 }, { entryId: "e3", version: 1 }] }),
    "Lançamento excluído, com mais 2 parcela(s) em aberto da série.",
  )
  assert.equal(deletionDoneMessage({}), "Lançamento excluído.")
})

test("deletion errors are neutral and actionable", () => {
  assert.match(describeFinancialEntryError(new ApiError(409, "x", "STALE_VERSION"), "delete"), /alterado por outra operação/)
  assert.match(describeFinancialEntryError(new ApiError(409, "x", "FINANCIAL_PERIOD_CLOSED"), "delete"), /período financeiro/)
  assert.match(describeFinancialEntryError(new ApiError(403, "x"), "delete"), /permissão para excluir/)
  assert.match(describeFinancialEntryError(new ApiError(404, "x"), "delete"), /já foi excluído/)
})

test("the table offers Excluir with a confirmation dialog; nothing is deleted on click alone", () => {
  const table = read("features/financial-entries/components/financial-entries-table.tsx")
  const page = read("features/financial-entries/pages/financial-entries-page.tsx")
  assert.match(table, /onDelete\(entry\)/)
  assert.match(table, />\s*\{deletingId === entry\.id \? "Excluindo…" : "Excluir"\}/)
  assert.match(page, /mode: "delete"/)
  assert.match(page, /deletionConfirmation\(dialog\.entry\)/)
  assert.match(page, /useDeleteFinancialEntry\(/)
})

test("after a deletion the list never stays on a page that no longer exists", () => {
  const page = read("features/financial-entries/pages/financial-entries-page.tsx")
  assert.match(page, /page > 0 && page >= totalPages/)
  assert.match(page, /setPage\(Math\.max\(totalPages - 1, 0\)\)/)
})
