import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { createBankTransfer, deleteBankTransfer, listBankTransfers } from "../src/features/bank-transfers/api/bank-transfers-api.ts"
import { bankTransferErrorMessage, validateTransferForm } from "../src/features/bank-transfers/lib/bank-transfer-form.ts"
import { navigationModules } from "../src/components/layout/navigation.ts"
import { ApiError } from "../src/lib/api/api-client.ts"

// #595: transferências entre contas pelos contratos §16/§17 do frontend-api-contract.

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })
const KEY = "k0000000-0000-4000-8000-000000000001"

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

function capture() {
  const calls = []
  globalThis.fetch = async (path, options = {}) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-XSRF-TOKEN", token: "t" })
    calls.push({ path, options })
    return Response.json({ items: [], page: 0, size: 50, totalItems: 0, totalPages: 0 })
  }
  return calls
}

test("API uses the official transfer endpoints, Idempotency-Key and version in the query", async () => {
  const calls = capture()
  await listBankTransfers("c1", 2)
  await createBankTransfer("c1", { originBankAccountId: "b1", destinationBankAccountId: "b2", transferDate: "2026-12-01", amount: "150.00", description: "Aplicação" }, KEY)
  await deleteBankTransfer("c1", { id: "t1", version: 4 }, KEY)

  assert.equal(calls[0].path, "/api/companies/c1/bank-transfers?page=2&size=50")
  assert.equal(calls[1].path, "/api/companies/c1/bank-transfers")
  assert.equal(calls[1].options.method, "POST")
  assert.equal(new Headers(calls[1].options.headers).get("Idempotency-Key"), KEY)
  assert.deepEqual(JSON.parse(calls[1].options.body), {
    values: { originBankAccountId: "b1", destinationBankAccountId: "b2", transferDate: "2026-12-01", amount: "150.00", description: "Aplicação" },
  })
  assert.equal(calls[2].path, "/api/companies/c1/bank-transfers/t1?expectedVersion=4")
  assert.equal(calls[2].options.method, "DELETE")
  assert.equal(calls[2].options.body, undefined)
})

test("form keeps money exact and blocks obviously invalid transfers before sending", () => {
  const base = { origin: "b1", destination: "b2", date: "2026-12-01", amount: "1.500,75", description: "  Resgate  " }
  assert.deepEqual(validateTransferForm(base), {
    ok: true,
    values: { originBankAccountId: "b1", destinationBankAccountId: "b2", transferDate: "2026-12-01", amount: "1500.75", description: "Resgate" },
  })
  assert.match(validateTransferForm({ ...base, destination: "b1" }).message, /diferentes/)
  assert.match(validateTransferForm({ ...base, origin: "" }).message, /origem e destino/)
  assert.match(validateTransferForm({ ...base, date: "" }).message, /data/)
  assert.match(validateTransferForm({ ...base, amount: "0,00" }).message, /maior que zero/)
  assert.match(validateTransferForm({ ...base, amount: "10,555" }).message, /valor/)
})

test("errors are neutral; a disabled feature is reported as unavailable, not as empty", () => {
  assert.match(bankTransferErrorMessage(new ApiError(404, "x"), "list"), /não estão disponíveis neste ambiente/)
  assert.match(bankTransferErrorMessage(new ApiError(404, "x"), "create"), /não estão disponíveis neste ambiente/)
  assert.match(bankTransferErrorMessage(new ApiError(404, "x", "BANK_TRANSFER_NOT_FOUND"), "delete"), /já foi excluída/)
  assert.match(bankTransferErrorMessage(new ApiError(409, "x", "INSUFFICIENT_ACTIVE_ACCOUNTS"), "create"), /duas contas ativas/)
  assert.match(bankTransferErrorMessage(new ApiError(409, "x", "FINANCIAL_PERIOD_CLOSED"), "delete"), /período financeiro/)
  assert.match(bankTransferErrorMessage(new ApiError(409, "x", "STALE_VERSION"), "delete"), /alterada/)
  assert.match(bankTransferErrorMessage(new ApiError(403, "x"), "create"), /permissão/)
  assert.match(bankTransferErrorMessage(new ApiError(503, "x"), "create"), /Tente novamente/)
})

test("Transferências is a real screen in Fluxo de caixa, gated by bank account permissions", () => {
  const fluxo = navigationModules.find((module) => module.id === "fluxo")
  const item = fluxo.items.find((candidate) => candidate.id === "transf")
  assert.equal(item.path, "/cash-flow/transfers")
  assert.deepEqual(item.permissions, ["BANK_ACCOUNT_VIEW", "BANK_ACCOUNT_MANAGE"])

  const router = read("app/router/app-router.tsx")
  assert.match(router, /path="\/cash-flow\/transfers"/)
  assert.match(router, /<BankTransfersPage \/>/)

  const page = read("features/bank-transfers/pages/bank-transfers-page.tsx")
  assert.match(page, /<Pager/)
  assert.match(page, /<ConfirmDialog/)
  assert.match(page, /hasPermission\("BANK_ACCOUNT_MANAGE"\)/)
  assert.match(page, /formatExactCurrency\(/)
  assert.doesNotMatch(page, /Number\(|parseFloat\(/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})

test("the dialog loads every account page and cannot be abandoned while saving", () => {
  const page = read("features/bank-transfers/pages/bank-transfers-page.tsx")
  // Todas as páginas de contas, não só as 100 primeiras.
  assert.match(page, /loadAllPages\(\(page\) => listBankAccounts\(companyId, \{ page, size: 100 \}\)\)/)
  // Cancelar fica desabilitado com a gravação em andamento (a chave de idempotência vive no diálogo).
  assert.match(page, /<button className="btn sec" type="button" disabled=\{save\.isPending\} onClick=\{onClose\}>/)
})
