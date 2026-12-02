import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { getOpenTitlesAging, listOpenTitlePartnerTotals, listOpenTitles } from "../src/features/reports/api/reports-api.ts"

// #668: filtro por centro (com subcentros) e % vencido nos títulos em aberto.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("aging, list and partner totals carry the same result center filter", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    calls.push(new URL(path, "http://x"))
    return Response.json({ items: [], page: 0, size: 10, totalItems: 0, totalPages: 0 })
  }
  const filter = { direction: "INCOME", asOf: "2026-12-01", scope: "ALL", resultCenterId: "rc1" }
  await getOpenTitlesAging("c1", "INCOME", "2026-12-01", "ALL", "rc1")
  await listOpenTitles("c1", filter, 0, 10)
  await listOpenTitlePartnerTotals("c1", filter, 0, 10)
  await getOpenTitlesAging("c1", "INCOME", "2026-12-01", "ALL")
  await listOpenTitles("c1", { ...filter, resultCenterId: undefined }, 0, 10)

  for (const url of calls.slice(0, 3)) assert.equal(url.searchParams.get("resultCenterId"), "rc1")
  for (const url of calls.slice(3)) assert.equal(url.searchParams.has("resultCenterId"), false)
})

test("the screen filters by center and shows the server overdue percentage", () => {
  const page = read("features/reports/pages/open-titles-page.tsx")
  assert.match(page, /resultCenterId: center \|\| undefined/)
  assert.match(page, /useOpenTitlesAging\(companyId, direction, asOf, scope, center \|\| undefined\)/)
  assert.match(page, /data\.overduePercent\.replace\("\.", ","\)/)
  // Trocar de empresa não leva o centro da empresa anterior para a nova.
  assert.match(page, /const center = centerChoice\.companyId === companyId \? centerChoice\.id : ""/)
  assert.doesNotMatch(page, /id="ttCR"\s+disabled\s/)
  for (const match of page.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})
