import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  buildContractAdjustmentRequest,
  contractAdjustmentErrorMessage,
  economicIndexOptions,
} from "../src/features/contracts/lib/contract-adjustment.ts"
import {
  applyContractAdjustment,
  listContractAdjustments,
} from "../src/features/contracts/api/contracts-api.ts"
import { ApiError } from "../src/lib/api/api-client.ts"

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

test("percent text is normalized without floating point (#810)", () => {
  const request = buildContractAdjustmentRequest("4,625", false, "IPCA", 3)
  assert.deepEqual(request, {
    percent: "4.625",
    negativeConfirmed: false,
    indexType: "IPCA",
    expectedVersion: 3,
  })
  assert.equal(buildContractAdjustmentRequest(" -2.5 ", true, "", 0).percent, "-2.5")
  assert.equal(buildContractAdjustmentRequest("-2.5", true, "", 0).indexType, null)
  assert.equal(buildContractAdjustmentRequest("100", false, "", 0).percent, "100")
})

test("invalid percents are rejected before reaching the API", () => {
  for (const bad of ["", "abc", "1e2", "100.01", "-100.5", "1.23456", "1000", "1,2,3"]) {
    assert.equal(buildContractAdjustmentRequest(bad, false, "", 0), null, bad)
  }
})

test("index options cover the homologated indexes plus none", () => {
  assert.deepEqual(
    economicIndexOptions.map((option) => option.value),
    ["", "IPCA", "IGP_M", "INPC", "INCC", "IGP_DI"],
  )
})

test("error messages explain conflicts and permissions", () => {
  assert.match(contractAdjustmentErrorMessage(new ApiError(409, "x", "CONTRACT_STALE_VERSION")), /outro usuário/)
  assert.match(contractAdjustmentErrorMessage(new ApiError(403, "x")), /acesso/)
  assert.match(contractAdjustmentErrorMessage(new ApiError(400, "x")), /percentual/i)
})

test("API client posts to the contract adjustments route", async () => {
  const calls = []
  globalThis.fetch = async (url, init) => {
    calls.push({ url: String(url), init })
    return new Response(JSON.stringify(init?.method === "POST" ? { id: "a1" } : []), {
      status: init?.method === "POST" ? 201 : 200,
      headers: { "Content-Type": "application/json" },
    })
  }
  await listContractAdjustments("c1", "k1")
  await applyContractAdjustment("c1", "k1", {
    percent: "5",
    negativeConfirmed: false,
    indexType: null,
    expectedVersion: 0,
  })
  const routeCalls = calls.filter((call) => call.url.endsWith("/api/companies/c1/contracts/k1/adjustments"))
  assert.equal(routeCalls.length, 2)
  const post = routeCalls.find((call) => call.init?.method === "POST")
  assert.ok(post)
  assert.equal(JSON.parse(post.init.body).percent, "5")
})

test("contracts page offers Reajustar and explains the locked amount", () => {
  const page = readFileSync(
    new URL("../src/features/contracts/pages/contracts-page.tsx", import.meta.url),
    "utf8",
  )
  assert.match(page, /Reajustar/)
  assert.match(page, /CONTRACT_AMOUNT_LOCKED_BY_ADJUSTMENTS/)
  assert.match(page, /ContractAdjustmentDialog/)
  const dialog = page.slice(page.indexOf("function ContractAdjustmentDialog"))
  assert.match(dialog, /status === 409[\s\S]*invalidateQueries\(\{ queryKey: \["contracts", companyId\] \}\)/)
})
