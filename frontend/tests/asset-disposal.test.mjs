import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  disposeAsset,
  reverseAssetDisposal,
} from "../src/features/assets/api/assets-api.ts"
import {
  assetDisposalErrorMessage,
  assetDisposalReasonOptions,
  buildAssetDisposalRequest,
} from "../src/features/assets/lib/asset-disposal.ts"

const originalFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = originalFetch
})

const asset = { id: "a1", acquisitionDate: "2026-01-10", version: 3 }

test("disposal reasons follow the homologated reference labels", () => {
  assert.deepEqual(
    assetDisposalReasonOptions.map((option) => [option.value, option.label, option.hasConsideration]),
    [
      ["SALE", "Venda", true],
      ["TRADE_IN", "Troca na compra de outro bem", true],
      ["SCRAP", "Sucata / descarte", false],
      ["LOSS", "Perda, furto ou roubo", false],
      ["DONATION", "Doação", false],
    ],
  )
})

test("sale requires a positive exact amount and keeps the buyer", () => {
  assert.deepEqual(
    buildAssetDisposalRequest(asset, {
      disposalDate: "2026-03-15",
      reason: "SALE",
      amount: "1.000,50",
      buyerPartnerId: "p1",
    }),
    {
      ok: true,
      request: {
        expectedVersion: 3,
        disposalDate: "2026-03-15",
        reason: "SALE",
        amount: "1000.50",
        buyerPartnerId: "p1",
      },
    },
  )

  for (const amount of ["", "0", "0,00", "10,001", "abc"]) {
    assert.equal(
      buildAssetDisposalRequest(asset, {
        disposalDate: "2026-03-15",
        reason: "TRADE_IN",
        amount,
        buyerPartnerId: "",
      }).ok,
      false,
      amount,
    )
  }
})

test("non-sale reasons drop amount and buyer instead of sending them", () => {
  assert.deepEqual(
    buildAssetDisposalRequest(asset, {
      disposalDate: "2026-02-01",
      reason: "SCRAP",
      amount: "500,00",
      buyerPartnerId: "p1",
    }),
    {
      ok: true,
      request: {
        expectedVersion: 3,
        disposalDate: "2026-02-01",
        reason: "SCRAP",
        amount: null,
        buyerPartnerId: null,
      },
    },
  )
})

test("date is required and cannot precede the acquisition", () => {
  for (const disposalDate of ["", "2026-01-09"]) {
    assert.equal(
      buildAssetDisposalRequest(asset, {
        disposalDate,
        reason: "DONATION",
        amount: "",
        buyerPartnerId: "",
      }).ok,
      false,
    )
  }
  assert.equal(
    buildAssetDisposalRequest(asset, {
      disposalDate: "2026-01-10",
      reason: "DONATION",
      amount: "",
      buyerPartnerId: "",
    }).ok,
    true,
  )
})

test("disposal API posts commands with the asset version", async () => {
  const calls = []
  globalThis.fetch = async (path, init = {}) => {
    if (path === "/api/auth/csrf") {
      return Response.json({ headerName: "X-CSRF-TOKEN", token: "csrf" })
    }
    calls.push({ path, method: init.method, body: init.body })
    return Response.json({ id: "a1", version: 4 })
  }

  await disposeAsset("c1", "a1", {
    expectedVersion: 3,
    disposalDate: "2026-03-15",
    reason: "SALE",
    amount: "10.00",
    buyerPartnerId: null,
  })
  await reverseAssetDisposal("c1", { id: "a1", version: 4 })

  assert.deepEqual(calls, [
    {
      path: "/api/companies/c1/assets/a1/disposal",
      method: "POST",
      body: JSON.stringify({
        expectedVersion: 3,
        disposalDate: "2026-03-15",
        reason: "SALE",
        amount: "10.00",
        buyerPartnerId: null,
      }),
    },
    {
      path: "/api/companies/c1/assets/a1/disposal/reversal",
      method: "POST",
      body: JSON.stringify({ expectedVersion: 4 }),
    },
  ])
})

test("conflict codes become user messages", () => {
  assert.match(assetDisposalErrorMessage("ASSET_ALREADY_DISPOSED", 409), /já foi baixado/)
  assert.match(assetDisposalErrorMessage("ASSET_NOT_DISPOSED", 409), /não está baixado/)
  assert.match(assetDisposalErrorMessage("ASSET_STALE_VERSION", 409), /alterado por outro usuário/)
  assert.match(assetDisposalErrorMessage(undefined, 403), /não permite/)
  assert.match(assetDisposalErrorMessage("ASSET_NOT_FOUND", 404), /não encontrado/)
  assert.match(assetDisposalErrorMessage("INVALID_ASSET", 400), /Confira/)
})

test("page offers dedicated dispose and reverse actions, not a status in the edit form", () => {
  const page = readFileSync(
    new URL("../src/features/assets/pages/assets-page.tsx", import.meta.url),
    "utf8",
  )

  assert.match(page, /Baixar \/ vender/)
  assert.match(page, /Reverter baixa/)
  assert.match(page, /disposeAsset\(/)
  assert.match(page, /reverseAssetDisposal\(/)
  // O formulário de edição continua sem a opção "Baixado".
  const dialog = page.slice(page.indexOf("function AssetDialog"))
  assert.doesNotMatch(dialog, /value="DISPOSED"/)
})
