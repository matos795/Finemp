import { afterEach, test } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  SYNC_STATUS_FILTERS,
  attemptStatusLabel,
  canCancelRun,
  conflictDiagnosticLabel,
  cancelRunError,
  eventActorLabel,
  syncFailureLabel,
  syncSourceOptions,
} from "../src/features/accounting-area/lib/sync-history.ts"
import {
  cancelSyncRun,
  getSourceSyncSchedule,
  saveSourceSyncSchedule,
  listSourceSyncRuns,
  listSyncRunAttempts,
  listSyncRunEvents,
} from "../src/features/accounting-area/api/accounting-area-api.ts"
import { findAccountingScreenById } from "../src/features/accounting-area/lib/accounting-screens.ts"

// #581: histórico de sincronizações por fonte com os contratos oficiais de SyncRun.

const originalFetch = globalThis.fetch
afterEach(() => {
  globalThis.fetch = originalFetch
})

function read(path) {
  return readFileSync(new URL(`../src/${path}`, import.meta.url), "utf8")
}

function capture(body = { items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }) {
  const calls = []
  globalThis.fetch = async (path, init) => {
    if (path === "/api/auth/csrf") return Response.json({ headerName: "X-CSRF-TOKEN", token: "t" })
    calls.push({ path, method: init?.method ?? "GET" })
    return init?.method === "DELETE" ? new Response(null, { status: 204 }) : Response.json(body)
  }
  return calls
}

test("history API uses the official SyncRun endpoints and omits an empty status filter", async () => {
  const calls = capture()

  await listSourceSyncRuns("s1", { status: null, page: 2, size: 20 })
  await listSourceSyncRuns("s1", { status: "FAILED", page: 0, size: 20 })
  await listSyncRunEvents("s1", "r1")
  await listSyncRunAttempts("s1", "r1")
  await cancelSyncRun("s1", "r1")

  const first = new URL(calls[0].path, "http://x")
  assert.equal(first.pathname, "/api/accounting-sources/s1/sync-runs")
  assert.equal(first.searchParams.has("status"), false)
  assert.equal(first.searchParams.get("page"), "2")
  assert.equal(new URL(calls[1].path, "http://x").searchParams.get("status"), "FAILED")
  assert.equal(new URL(calls[2].path, "http://x").pathname, "/api/accounting-sources/s1/sync-runs/r1/events")
  assert.equal(new URL(calls[3].path, "http://x").pathname, "/api/accounting-sources/s1/sync-runs/r1/attempts")
  assert.equal(calls[4].method, "DELETE")
  assert.equal(new URL(calls[4].path, "http://x").pathname, "/api/accounting-sources/s1/sync-runs/r1")
})

test("only a run still waiting for the Connector can be cancelled (backend rule)", () => {
  assert.equal(canCancelRun({ status: "REQUESTED" }), true)
  for (const status of ["RUNNING", "SUCCEEDED", "FAILED", "CANCELLED"]) {
    assert.equal(canCancelRun({ status }), false, status)
  }
  assert.match(cancelRunError(409), /aguardando/i)
  assert.match(cancelRunError(403), /QUESTOR_SYNC/)
})

test("failure codes get neutral labels and keep the raw code; unknown codes are not invented", () => {
  assert.equal(syncFailureLabel("DATA_CONFLICT"), "conflito com dados já publicados (DATA_CONFLICT)")
  assert.equal(syncFailureLabel("RESOURCE_LIMIT"), "volume acima do limite (RESOURCE_LIMIT)")
  assert.equal(syncFailureLabel("NEW_CODE"), "falha (NEW_CODE)")
  assert.equal(syncFailureLabel(null), "")
})

test("conflict diagnostics are sanitized enums with neutral fallback", () => {
  assert.equal(
    conflictDiagnosticLabel("MOVEMENT_AMOUNT_MISMATCH"),
    "valor do lançamento diverge (MOVEMENT_AMOUNT_MISMATCH)",
  )
  assert.equal(conflictDiagnosticLabel("NEW_DIAGNOSTIC"), "diagnóstico de conflito (NEW_DIAGNOSTIC)")
  assert.equal(conflictDiagnosticLabel(null), "")
})

test("events and attempts are described without exposing identifiers", () => {
  assert.equal(eventActorLabel("USER"), "Usuário")
  assert.equal(eventActorLabel("CONNECTOR"), "FINEMP Connector")
  assert.equal(eventActorLabel("SYSTEM"), "FINEMP")
  assert.equal(attemptStatusLabel("EXPIRED"), "Interrompida (prazo expirado)")
  assert.equal(attemptStatusLabel("SUCCEEDED"), "Concluída")
})

test("file-import sources have their own history and stay out of SyncRun history", () => {
  const options = syncSourceOptions([
    { accountingSourceId: "a", type: "QUESTOR", connectionMode: "CONNECTOR", active: true, latestRun: null, latestSucceededRun: null },
    { accountingSourceId: "b", type: "FILE_IMPORT", connectionMode: "DIRECT", active: true, latestRun: null, latestSucceededRun: null },
    { accountingSourceId: "c", type: "QUESTOR", connectionMode: "DIRECT", active: false, latestRun: null, latestSucceededRun: null },
  ])
  assert.deepEqual(options.map((option) => option.id), ["a", "c"])
  assert.equal(options[0].label, "Questor · FINEMP Connector")
  assert.equal(options[1].label, "Questor · Leitura direta · inativa")
  assert.deepEqual(SYNC_STATUS_FILTERS.map((filter) => filter.value), [null, "REQUESTED", "RUNNING", "SUCCEEDED", "FAILED", "CANCELLED"])
})

test("the screen is a published FINEMP screen under Base contábil, wired to real data and actions", () => {
  const screen = findAccountingScreenById("ctbsync")
  assert.equal(screen.status, "available")
  assert.equal(screen.path, "/contabilidade/central-de-fechamento/base-contabil/sincronizacoes")

  const layout = read("features/accounting-area/components/accounting-area-layout.tsx")
  assert.match(layout, /"ctbsync"/)
  assert.match(layout, /SyncHistoryScreen/)

  const page = read("features/accounting-area/pages/sync-history-screen.tsx")
  const modal = read("features/accounting-area/components/sync-run-detail-modal.tsx")
  assert.match(page, /listSourceSyncRuns\(/)
  assert.match(page, /cancelSyncRun\(/)
  assert.match(page, /window\.confirm\(/)
  assert.match(page, /<Pager/)
  assert.match(modal, /listSyncRunEvents\(/)
  assert.match(modal, /listSyncRunAttempts\(/)
  assert.match(modal, /conflictDiagnosticLabel\(attempt\.diagnosticCode\)/)
  for (const source of [page, modal]) {
    assert.doesNotMatch(source, /sincronizad[oa] até/i)
    assert.doesNotMatch(source, /requestedByUserId|actorId/)
    for (const match of source.matchAll(/<button\b[\s\S]*?>/g)) {
      assert.match(match[0], /onClick=|type="submit"|disabled(?!=\{false\})/, match[0])
    }
  }
})

test("an open detail follows the refreshed run and keeps polling while it is active", () => {
  const page = read("features/accounting-area/pages/sync-history-screen.tsx")
  const modal = read("features/accounting-area/components/sync-run-detail-modal.tsx")
  // O modal recebe a linha atualizada do histórico, não uma cópia congelada.
  assert.match(page, /runs\.data\?\.items\.find\(\(run\) => run\.id === detail\.id\)/)
  assert.match(modal, /refetchInterval: active \? 5_000 : false/)
  assert.match(modal, /\[run\.status, refetchEvents, refetchAttempts\]/)
})

test("history refreshes when the source's latest run changes, whatever screen requested it", () => {
  const page = read("features/accounting-area/pages/sync-history-screen.tsx")
  assert.match(page, /latestRunSignature/)
  assert.match(page, /queryKey: accountingQueryKey\(userId, "sync-runs", companyId, sourceId, latestRunSignature/)
  assert.match(page, /previousQuery\?\.queryKey\[4\] === sourceId \? previous : undefined/)
})


test("scheduled sync client reads and writes the source-scoped configuration with optimistic version", async () => {
  const calls = []
  globalThis.fetch = async (path, init = {}) => {
    if (path === "/api/auth/csrf") {
      return Response.json({ headerName: "X-CSRF-TOKEN", token: "csrf-token" })
    }

    calls.push({ path, method: init.method ?? "GET", body: init.body })
    return Response.json({
      accountingSourceId: "s1",
      configured: true,
      enabled: true,
      localTime: "20:00",
      zoneId: "America/Sao_Paulo",
      windowStrategy: "CURRENT_MONTH_TO_TODAY",
      nextRunAt: "2026-12-03T23:00:00Z",
      lastEnqueuedAt: null,
      version: 3,
    })
  }

  await getSourceSyncSchedule("s1")
  await saveSourceSyncSchedule("s1", {
    enabled: true,
    localTime: "20:00",
    zoneId: "America/Sao_Paulo",
    expectedVersion: 3,
  })

  assert.equal(calls[0].path, "/api/accounting-sources/s1/sync-schedule")
  assert.equal(calls[0].method, "GET")
  assert.equal(calls[1].path, "/api/accounting-sources/s1/sync-schedule")
  assert.equal(calls[1].method, "PUT")
  assert.deepEqual(JSON.parse(calls[1].body), {
    enabled: true,
    localTime: "20:00",
    zoneId: "America/Sao_Paulo",
    expectedVersion: 3,
  })
})

test("sync history publishes schedule controls without replacing manual synchronization", () => {
  const page = read("features/accounting-area/pages/sync-history-screen.tsx")
  const panel = read("features/accounting-area/components/sync-schedule-panel.tsx")
  const manual = read("features/accounting-area/components/sources-sync-panel.tsx")

  assert.match(page, /SyncSchedulePanel/)
  assert.match(page, /<SyncSchedulePanel key=\{sourceId\}/)
  assert.match(panel, /Sincronização programada/)
  assert.match(panel, /Do primeiro dia do mês até hoje/)
  assert.match(panel, /getSourceSyncSchedule/)
  assert.match(panel, /saveSourceSyncSchedule/)
  assert.match(panel, /accountingQueryKey\(userId, "sync-schedule", submitted\.sourceId\)/)
  assert.match(panel, /expectedVersion: current\.version/)
  assert.match(panel, /A sincronização manual continua disponível/)
  assert.doesNotMatch(panel, /new Date\([^)]*startDate|setDate\(|getDate\(/)

  assert.match(manual, /requestSourceSync/)
  assert.match(manual, /Sincronizar período/)
})
