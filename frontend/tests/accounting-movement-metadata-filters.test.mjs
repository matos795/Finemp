import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  readMovementMetadataFilters,
  writeMovementMetadataFilters,
} from "../src/features/accounting-area/lib/movement-metadata-filters.ts"
import { searchMovements } from "../src/features/accounting-area/api/accounting-data-api.ts"

const originalFetch = globalThis.fetch
afterEach(() => { globalThis.fetch = originalFetch })

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("metadata filters round-trip through the URL without dropping account/source context", () => {
  const current = new URLSearchParams("conta=a1&fonte=s1&lote=%20L-7%20&documento=D-9&origem=FI")
  assert.deepEqual(readMovementMetadataFilters(current), {
    batchCode: "L-7",
    documentNumber: "D-9",
    originCode: "FI",
  })

  const next = writeMovementMetadataFilters(current, {
    batchCode: " L-8 ",
    documentNumber: "",
    originCode: " FP ",
  })

  assert.equal(next.get("conta"), "a1")
  assert.equal(next.get("fonte"), "s1")
  assert.equal(next.get("lote"), "L-8")
  assert.equal(next.has("documento"), false)
  assert.equal(next.get("origem"), "FP")

  const withInternalSpace = writeMovementMetadataFilters(new URLSearchParams(), {
    batchCode: "",
    documentNumber: " DOC 200 ",
    originCode: "",
  })
  assert.equal(withInternalSpace.get("documento"), "DOC 200")
})

test("movement API sends metadata filters only when filled", async () => {
  const calls = []
  globalThis.fetch = async (path) => {
    calls.push(path)
    return Response.json({ items: [], page: 0, size: 50, totalItems: 0, totalPages: 0, totals: { debit: "0", credit: "0" } })
  }

  await searchMovements("c1", {
    accountingSourceId: "s1",
    batchCode: " LOT-1 ",
    documentNumber: "",
    originCode: " FI ",
    startDate: "2026-03-01",
    endDate: "2026-03-31",
    page: 0,
    size: 50,
  })

  const url = new URL(calls[0], "http://x")
  assert.equal(url.searchParams.get("batchCode"), "LOT-1")
  assert.equal(url.searchParams.has("documentNumber"), false)
  assert.equal(url.searchParams.get("originCode"), "FI")
})

test("Movimentos exposes lote, documento and origem without calculating totals in React", () => {
  const screen = read("features/accounting-area/pages/movements-screen.tsx")
  assert.match(screen, /readMovementMetadataFilters\(/)
  assert.match(screen, /writeMovementMetadataFilters\(/)
  assert.match(screen, />Lote</)
  assert.match(screen, />Documento</)
  assert.match(screen, />Origem</)
  assert.match(screen, /batchCode: metadataFilters\.batchCode/)
  assert.match(screen, /documentNumber: metadataFilters\.documentNumber/)
  assert.match(screen, /originCode: metadataFilters\.originCode/)
  assert.match(screen, /defaultValue=\{metadataFilters\.batchCode\}/)
  assert.match(screen, /defaultValue=\{metadataFilters\.documentNumber\}/)
  assert.match(screen, /list=\{catalog\.data\?\.availability === "AVAILABLE" \? "movement-origin-options" : undefined\}/)
  assert.match(screen, /<datalist id="movement-origin-options">/)
  assert.doesNotMatch(screen, /<select\s+id="movement-origin"/)
  assert.match(screen, /onBlur=/)
  assert.match(screen, /data\.totals\.debit/)
  assert.doesNotMatch(screen, /reduce\(/)
})

test("changing metadata filters invalidates paging and previous-filter placeholder data", () => {
  const screen = read("features/accounting-area/pages/movements-screen.tsx")
  assert.match(screen, /setPage\(0\)/)
  assert.match(screen, /previousQuery\?\.queryKey\[7\] === metadataFilters\.batchCode/)
  assert.match(screen, /previousQuery\?\.queryKey\[8\] === metadataFilters\.documentNumber/)
  assert.match(screen, /previousQuery\?\.queryKey\[9\] === metadataFilters\.originCode/)
})

test("batch and document metadata can apply their exact value as a filter", () => {
  const detail = read("features/accounting-area/components/movement-metadata-detail.tsx")
  assert.match(detail, /onFilter\?:/)
  assert.match(detail, /const filterField =/)
  assert.match(detail, /field\.key === "batchCode"/)
  assert.match(detail, /field\.key === "documentNumber"/)
  assert.match(detail, /onFilter\(filterField, field\.value/)
})
