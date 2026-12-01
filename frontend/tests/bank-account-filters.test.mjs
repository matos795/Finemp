import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  BANK_ACCOUNT_STATUS_FILTERS,
  bankAccountFilterActive,
  bankAccountListParams,
  bankAccountsEmptyMessage,
  defaultBankAccountFilter,
} from "../src/features/bank-accounts/lib/bank-account-filter.ts"

// #613: filtros server-side de contas bancárias (search, type, active).

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("only active filters become query parameters; the search is trimmed", () => {
  const plain = bankAccountListParams({ page: 0, size: 50 })
  assert.equal(plain.toString(), "page=0&size=50")

  const params = bankAccountListParams(
    { page: 2, size: 50 },
    { search: "  caixa  ", type: "CASH", active: "false" },
  )
  assert.equal(params.get("search"), "caixa")
  assert.equal(params.get("type"), "CASH")
  assert.equal(params.get("active"), "false")
  assert.equal(params.get("page"), "2")

  const blank = bankAccountListParams({ page: 0, size: 50 }, { search: "   ", type: "", active: "" })
  for (const key of ["search", "type", "active"]) assert.equal(blank.has(key), false, key)
})

test("the default shows every account, as the screen did before filters", () => {
  assert.deepEqual(defaultBankAccountFilter, { search: "", type: "", active: "" })
  assert.equal(bankAccountFilterActive(defaultBankAccountFilter), false)
  assert.equal(bankAccountFilterActive({ ...defaultBankAccountFilter, active: "true" }), true)
  assert.deepEqual(BANK_ACCOUNT_STATUS_FILTERS.map((option) => option.value), ["", "true", "false"])
  assert.equal(bankAccountsEmptyMessage(false), "Nenhuma conta cadastrada.")
  assert.match(bankAccountsEmptyMessage(true), /filtro/i)
})

test("the API and the list hook carry the filter; full-list selectors stay unfiltered", () => {
  const api = read("features/bank-accounts/api/bank-accounts-api.ts")
  assert.match(api, /bankAccountListParams\(pagination, filter\)/)
  const hook = read("features/bank-accounts/hooks/use-bank-accounts.ts")
  assert.match(hook, /listBankAccounts\(\s*companyId!,\s*pagination,\s*filter,?\s*\)/)
  // useAllBankAccounts percorre todas as contas sem filtro.
  assert.doesNotMatch(hook.slice(hook.indexOf("export function useAllBankAccounts")), /filter/)
})

test("the screen wires search, type and status filters with paging reset and clamp", () => {
  const page = read("features/bank-accounts/pages/bank-accounts-page.tsx")
  assert.match(page, /className="filters"/)
  assert.match(page, /useCompanyPage\(companyId, JSON\.stringify\(filter\)\)/)
  assert.match(page, /bankAccountTypes\.map/)
  assert.match(page, /Limpar filtros/)
  assert.match(page, /bankAccountsEmptyMessage\(filtered\)/)
  assert.match(page, /page >= totalPages\) \{\s*setPage\(Math\.max\(totalPages - 1, 0\)\)/)
  // Criar com filtro ativo limpa o filtro para a conta nova aparecer.
  assert.match(page, /setFilter\(defaultBankAccountFilter\)/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})
