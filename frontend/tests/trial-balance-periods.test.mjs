import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  pickTrialBalancePeriod,
  trialBalancePeriodKey,
  trialBalancePeriodLabel,
} from "../src/features/accounting-area/lib/trial-balance-periods.ts"
import { getTrialBalancePeriods } from "../src/features/accounting-area/api/accounting-data-api.ts"

// #557: o Balancete é publicado com o período exato da sincronização. A tela
// escolhe entre os períodos publicados; nunca soma, recorta ou deriva um período.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

// Ordem da API: fim decrescente, depois início decrescente.
const PERIODS = [
  { startDate: "2026-03-01", endDate: "2026-03-31" },
  { startDate: "2026-01-01", endDate: "2026-03-31" },
  { startDate: "2026-03-01", endDate: "2026-03-26" },
  { startDate: "2026-02-01", endDate: "2026-02-28" },
]

test("the default is the published period of the competence month, preferring the one that starts on day 1", () => {
  assert.deepEqual(pickTrialBalancePeriod(PERIODS, "2026-03", null), PERIODS[0])
  assert.deepEqual(pickTrialBalancePeriod(PERIODS, "2026-02", null), PERIODS[3])

  // Só há um recorte acumulado terminando no mês: é o que existe, exatamente como publicado.
  const accumulated = [{ startDate: "2026-01-01", endDate: "2026-04-30" }]
  assert.deepEqual(pickTrialBalancePeriod(accumulated, "2026-04", null), accumulated[0])

  // Mês parcial: snapshot até o dia sincronizado.
  const partial = [{ startDate: "2026-05-01", endDate: "2026-05-20" }]
  assert.deepEqual(pickTrialBalancePeriod(partial, "2026-05", null), partial[0])
})

test("no period ending in the competence month means nothing is shown, never a neighbouring snapshot", () => {
  assert.equal(pickTrialBalancePeriod(PERIODS, "2026-04", null), null)
  assert.equal(pickTrialBalancePeriod([], "2026-03", null), null)
})

test("an explicit choice wins while it is still published", () => {
  const chosen = trialBalancePeriodKey(PERIODS[1])
  assert.deepEqual(pickTrialBalancePeriod(PERIODS, "2026-03", chosen), PERIODS[1])
  assert.deepEqual(pickTrialBalancePeriod(PERIODS, "2026-04", chosen), PERIODS[1])
  // Escolha que não está mais publicada cai no padrão da competência.
  assert.deepEqual(pickTrialBalancePeriod(PERIODS, "2026-03", "2025-01-01|2025-01-31"), PERIODS[0])
})

test("period labels say exactly what was published", () => {
  assert.equal(trialBalancePeriodLabel(PERIODS[0]), "01/03/2026 a 31/03/2026")
  assert.equal(trialBalancePeriodKey(PERIODS[2]), "2026-03-01|2026-03-26")
})

test("the periods API hits the official endpoint with the source id", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    calls.push(path)
    return Response.json({ accountingSourceId: "s1", items: [] })
  }

  await getTrialBalancePeriods("c1", "s1")

  const url = new URL(calls[0], "http://x")
  assert.equal(url.pathname, "/api/companies/c1/accounting-trial-balance-periods")
  assert.equal(url.searchParams.get("accountingSourceId"), "s1")
})

test("the screen queries the chosen published period, not the calendar month", () => {
  const screen = read("features/accounting-area/pages/trial-balance-screen.tsx")
  assert.match(screen, /getTrialBalancePeriods\(/)
  assert.match(screen, /pickTrialBalancePeriod\(/)
  assert.doesNotMatch(screen, /totalsPeriod\(/)
  assert.match(screen, /startDate: period\?\.startDate/)
  assert.match(screen, /Período publicado/)
  // Sem sugerir sincronização de fonte por arquivo nem "sincronizado até".
  assert.doesNotMatch(screen, /sincronizad[oa] até/i)
  for (const match of screen.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }

  const hooks = read("features/accounting-area/hooks/use-accounting-area-queries.ts")
  assert.match(hooks, /"trial-balance-periods"/)
})
