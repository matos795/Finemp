import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  accountFilterLabel,
  ledgerLink,
  readLedgerParams,
} from "../src/features/accounting-area/lib/account-ledger.ts"

// #583: razão por conta usando o filtro accountId que a API de movimentos já oferece.

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("the ledger link opens Movimentos filtered by account and source", () => {
  assert.equal(
    ledgerLink("acc 1", "src/2"),
    "/contabilidade/central-de-fechamento/base-contabil/movimentos?conta=acc+1&fonte=src%2F2",
  )
  assert.equal(ledgerLink("acc", null), "/contabilidade/central-de-fechamento/base-contabil/movimentos?conta=acc")
})

test("URL parameters are read back, and blanks mean no filter", () => {
  assert.deepEqual(readLedgerParams(new URLSearchParams("conta=a1&fonte=s1")), { accountId: "a1", sourceId: "s1" })
  assert.deepEqual(readLedgerParams(new URLSearchParams("conta=%20&fonte=")), { accountId: null, sourceId: null })
  assert.deepEqual(readLedgerParams(new URLSearchParams("")), { accountId: null, sourceId: null })
})

test("the filter label comes from the account's own lines, never invented", () => {
  const items = [
    { accountId: "a0", accountKey: "1.1.0.0", accountDescription: "Outra" },
    { accountId: "a1", accountKey: "1.1.01.001", accountDescription: "Caixa sintético" },
  ]
  assert.equal(accountFilterLabel(items, "a1"), "Caixa sintético · 1.1.01.001")
  assert.equal(accountFilterLabel(items, "missing"), null)
  assert.equal(accountFilterLabel([{ accountId: "a2", accountKey: "9", accountDescription: null }], "a2"), "9")
})

test("Movimentos filters by account through the official API and the URL", () => {
  const screen = read("features/accounting-area/pages/movements-screen.tsx")
  assert.match(screen, /useSearchParams\(/)
  assert.match(screen, /readLedgerParams\(/)
  assert.match(screen, /accountId: accountId \?\? undefined/)
  assert.match(screen, /Razão da conta/)
  assert.match(screen, /Remover filtro/)
  // Totais continuam vindo do backend para todo o filtro.
  assert.match(screen, /data\.totals\.debit/)
  assert.doesNotMatch(screen, /reduce\(/)
  for (const match of screen.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})

test("Plano de Contas opens the account ledger only for users who can read movements", () => {
  const chart = read("features/accounting-area/pages/chart-screen.tsx")
  assert.match(chart, /ledgerLink\(/)
  assert.match(chart, /access\.ledger &&/)
  for (const match of chart.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})

test("browser navigation keeps source and label consistent with the URL", () => {
  const screen = read("features/accounting-area/pages/movements-screen.tsx")
  // A fonte da URL prevalece sobre a escolha local (Voltar/Avançar do navegador).
  assert.match(screen, /effectiveSource\(sources\.options, ledger\.sourceId \?\? chosenSource\)/)
  // O rótulo guardado só vale para a conta a que pertence.
  assert.match(screen, /accountLabel\?\.accountId === accountId/)
})

test("a ledger filter only applies to a source of the current company, and resets paging", () => {
  const screen = read("features/accounting-area/pages/movements-screen.tsx")
  // Conta/fonte de outra empresa (URL antiga) não vira filtro e é limpa da URL.
  assert.match(screen, /const sourceKnown = ledger\.sourceId !== null && sources\.options\.some/)
  assert.match(screen, /const accountId = sourceKnown \? ledger\.accountId : null/)
  assert.match(screen, /\{ replace: true \}/)
  // A página pertence ao filtro: outra conta/fonte começa na página 1.
  assert.match(screen, /pageState\.key === filterKey \? pageState\.page : 0/)
})

test("the Plano de Contas link uses the source of the rows on screen, not the newly picked one", () => {
  const chart = read("features/accounting-area/pages/chart-screen.tsx")
  assert.match(chart, /ledgerLink\(item\.accountId, data\.accountingSourceId\)/)
  assert.doesNotMatch(chart, /ledgerLink\(item\.accountId, sourceId\)/)
})

test("a failed source discovery never drops the ledger filter nor shows company-wide movements", () => {
  const screen = read("features/accounting-area/pages/movements-screen.tsx")
  const hook = read("features/accounting-area/hooks/use-accounting-sources.ts")
  assert.match(hook, /loaded: sources\.isSuccess/)
  // Só limpa a URL quando a descoberta de fontes deu certo e confirmou a ausência.
  assert.match(screen, /if \(!sources\.loaded \|\| sourceKnown/)
  // Com filtro na URL e fontes não confirmadas, a consulta não roda sem a conta.
  assert.match(screen, /const ledgerPending = ledger\.accountId !== null && !sourceKnown/)
  assert.match(screen, /!ledgerPending/)
  assert.match(screen, /sources\.retry\(\)/)
})

test("rows and totals of another filter are never shown as the account's while loading", () => {
  const screen = read("features/accounting-area/pages/movements-screen.tsx")
  assert.match(screen, /previousQuery\?\.queryKey\[5\] === sourceId && previousQuery\?\.queryKey\[6\] === accountId/)
  assert.doesNotMatch(screen, /placeholderData: \(previous\) => previous/)
})
