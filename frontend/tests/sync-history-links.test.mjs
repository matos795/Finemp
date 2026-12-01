import { test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { syncCheck } from "../src/features/accounting-area/lib/base-diagnostics.ts"

// #586: Diagnóstico e Fontes contábeis levam ao histórico de sincronizações (#581).

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

test("a refused sync in the diagnostics points to the sync history", () => {
  const failed = syncCheck({ state: "ok", items: [{ type: "QUESTOR", latestRun: { status: "FAILED", failureCode: "DATA_CONFLICT" } }] })
  assert.equal(failed.status, "attention")
  assert.equal(failed.resolveScreenId, "ctbsync")
  const ok = syncCheck({ state: "ok", items: [{ type: "QUESTOR", latestRun: { status: "SUCCEEDED", failureCode: null } }] })
  assert.equal(ok.resolveScreenId, undefined)
})

test("the sources panel links to the sync history and closes the context modal", () => {
  const panel = read("features/accounting-area/components/sources-sync-panel.tsx")
  const modal = read("features/accounting-area/components/accounting-context-modal.tsx")
  assert.match(panel, /findAccountingScreenById\("ctbsync"\)/)
  assert.match(panel, /Histórico de sincronizações/)
  assert.match(panel, /onNavigate\(\)/)
  assert.match(modal, /<SourcesSyncPanel onNavigate=\{onClose\} \/>/)
  for (const match of panel.matchAll(/<button\b[\s\S]*?>/g)) {
    assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
  }
})
