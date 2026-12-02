import { test, afterEach } from "node:test"
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import {
  cancelSyncRun,
  createAccountingSource,
  getConnectorPresence,
  issueConnectorCredential,
  listAccountingSources,
  listConnectorCredentials,
  listSyncRuns,
  requestInitialSyncRun,
  revokeConnectorCredential,
  rotateConnectorCredential,
  updateAccountingSourceExternalReference,
} from "../src/features/platform-admin/api/platform-admin-api.ts"
import {
  connectorCredentialBadgeClass,
  connectorCredentialState,
  connectorCredentialStatus,
} from "../src/features/platform-admin/lib/connector-credential-status.ts"
import {
  accountingSourceConnectionLabel,
  accountingSourceTypeLabel,
  questorAccountingSources,
} from "../src/features/platform-admin/lib/accounting-source-labels.ts"
import {
  connectorPresenceActivityLabel,
  connectorPresenceSeenLabel,
  connectorPresenceStatusClass,
  connectorPresenceStatusLabel,
} from "../src/features/platform-admin/lib/connector-presence.ts"

const originalFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = originalFetch
})

test("connector administration API stays scoped to firm hierarchy and source", async () => {
  const calls = []

  globalThis.fetch = async (path, options = {}) => {
    calls.push({ path, options })

    if (path === "/api/auth/csrf") {
      return Response.json({
        headerName: "X-CSRF-TOKEN",
        token: "csrf-token",
      })
    }

    if (String(path).includes("/sync-runs") && options.method === "POST") {
      return Response.json({
        id: "run-1",
        accountingSourceId: "source-1",
        requestedByUserId: "user-1",
        mode: "INITIAL",
        status: "REQUESTED",
        startDate: "2026-07-01",
        endDate: "2026-07-01",
        requestedAt: "2026-11-18T17:00:00Z",
        startedAt: null,
        finishedAt: null,
        readCount: null,
        importedCount: null,
        skippedCount: null,
        failureCode: null,
      })
    }

    if (String(path).includes("/sync-runs")) {
      return Response.json({
        items: [],
        page: 0,
        size: 10,
        totalItems: 0,
        totalPages: 1,
      })
    }

    if (String(path).endsWith("/connector-presence")) {
      return Response.json({
        status: "ONLINE",
        lastSeenAt: "2026-12-02T12:00:00Z",
        lastActivity: "POLL",
        protocolVersion: 1,
      })
    }

    if (String(path).endsWith("/external-reference") && options.method === "PUT") {
      return Response.json({
        id: "source-1",
        companyId: "company-1",
        type: "QUESTOR",
        externalReference: "57",
        active: true,
        connectionMode: "CONNECTOR",
      })
    }

    if (String(path).includes("/accounting-sources") && options.method !== "POST") {
      return Response.json({
        items: [],
        page: 0,
        size: 100,
        totalItems: 0,
        totalPages: 1,
      })
    }

    const url = new URL(path, "https://example.invalid")

    if (url.pathname.endsWith("/connectors") && options.method !== "POST") {
      return Response.json({
        items: [],
        page: 0,
        size: 100,
        totalItems: 0,
        totalPages: 1,
      })
    }

    if (options.method === "DELETE") {
      return new Response(null, { status: 204 })
    }

    if (String(path).endsWith("/rotate")) {
      return Response.json({
        credential: {
          id: "cred-1",
          accountingFirmId: "firm-1",
          accountingSourceId: "source-1",
          label: "Connector Questor",
          createdAt: "2026-11-14T00:00:00Z",
          expiresAt: "2027-02-12T00:00:00Z",
          revokedAt: null,
          version: 2,
        },
        secret: "one-time-rotated",
      })
    }

    if (String(path).endsWith("/connectors")) {
      return Response.json({
        credential: {
          id: "cred-1",
          accountingFirmId: "firm-1",
          accountingSourceId: "source-1",
          label: "Connector Questor",
          createdAt: "2026-11-14T00:00:00Z",
          expiresAt: "2027-02-12T00:00:00Z",
          revokedAt: null,
          version: 0,
        },
        secret: "one-time-issued",
      })
    }

    return Response.json({
      id: "source-1",
      companyId: "company-1",
      type: "QUESTOR",
      externalReference: "synthetic-source",
      active: true,
      connectionMode: "DIRECT",
    })
  }

  await listAccountingSources("firm-1", "client-1", "company-1")
  await listConnectorCredentials("firm-1")
  await getConnectorPresence("firm-1", "source-1")
  await listSyncRuns("source-1")
  await requestInitialSyncRun(
    "source-1",
    "00000000-0000-4000-8000-000000000001",
    "2026-07-01",
    "2026-07-01",
  )
  await cancelSyncRun("source-1", "run-1")
  await createAccountingSource("firm-1", "client-1", "company-1", "synthetic-source")
  await updateAccountingSourceExternalReference(
    "firm-1",
    "client-1",
    "company-1",
    "source-1",
    " 57 ",
  )
  await issueConnectorCredential("firm-1", "source-1", "Connector Questor")
  await rotateConnectorCredential("firm-1", "cred-1")
  await revokeConnectorCredential("firm-1", "cred-1")

  assert.equal(
    calls[0].path,
    "/api/accounting-firms/firm-1/clients/client-1/companies/company-1/accounting-sources?page=0&size=100",
  )
  assert.equal(
    calls[1].path,
    "/api/admin/accounting-firms/firm-1/connectors?page=0&size=100",
  )

  assert.equal(
    calls[2].path,
    "/api/admin/accounting-firms/firm-1/accounting-sources/source-1/connector-presence",
  )

  const writes = calls.filter((call) =>
    call.path !== "/api/auth/csrf" &&
    ["POST", "PUT", "DELETE"].includes(call.options.method),
  )

  const syncRequest = writes.find((call) =>
    String(call.path).endsWith("/accounting-sources/source-1/sync-runs"),
  )
  assert.deepEqual(JSON.parse(syncRequest.options.body), {
    mode: "INITIAL",
    startDate: "2026-07-01",
    endDate: "2026-07-01",
  })
  assert.equal(
    new Headers(syncRequest.options.headers).get("Idempotency-Key"),
    "00000000-0000-4000-8000-000000000001",
  )

  const syncCancel = writes.find((call) =>
    String(call.path).endsWith("/accounting-sources/source-1/sync-runs/run-1"),
  )
  assert.equal(syncCancel.options.method, "DELETE")

  const sourceCreate = writes.find((call) =>
    String(call.path).includes("/accounting-sources") &&
    !String(call.path).includes("/sync-runs") &&
    !String(call.path).endsWith("/external-reference"),
  )
  assert.deepEqual(JSON.parse(sourceCreate.options.body), {
    type: "QUESTOR",
    externalReference: "synthetic-source",
  })

  const sourceUpdate = writes.find((call) =>
    String(call.path).endsWith("/accounting-sources/source-1/external-reference"),
  )
  assert.deepEqual(JSON.parse(sourceUpdate.options.body), {
    externalReference: "57",
  })

  const issue = writes.find((call) =>
    String(call.path).endsWith("/connectors") &&
    call.options.body &&
    JSON.parse(call.options.body).accountingSourceId === "source-1",
  )
  assert.deepEqual(JSON.parse(issue.options.body), {
    accountingSourceId: "source-1",
    label: "Connector Questor",
  })

  for (const call of writes) {
    const body = call.options.body ? String(call.options.body) : ""
    assert.doesNotMatch(body, /password|dsn|firebird|fdb|jdbc|username/i)

    const headers = new Headers(call.options.headers)
    assert.equal(headers.get("X-CSRF-TOKEN"), "csrf-token")
  }
})

test("connector UI keeps the one-time secret only in component memory and discards it on scope change", () => {
  const section = readFileSync(
    new URL("../src/features/platform-admin/components/connector-administration-section.tsx", import.meta.url),
    "utf8",
  )
  const page = readFileSync(
    new URL("../src/features/platform-admin/pages/platform-admin-page.tsx", import.meta.url),
    "utf8",
  )

  assert.ok(section.includes("useState<string | null>(null)"))
  assert.ok(section.includes("setOneTimeSecret(issued.secret)"))
  assert.ok(section.includes("setOneTimeSecret(rotated.secret)"))
  assert.ok(section.includes("setOneTimeSecret(null)"))
  assert.match(section, /accountingFirmId, clientId, companyId/)
  assert.match(section, /selectedSourceId/)

  assert.doesNotMatch(section, /localStorage|sessionStorage/)
  assert.doesNotMatch(section, /console\.(?:log|info|warn|error)/)

  assert.match(page, /ConnectorAdministrationSection/)
  assert.match(page, /selectedFirmId/)
  assert.match(page, /selectedClientId/)
  assert.match(page, /selectedCompanyId/)
})

test("connector UI never asks for ERP credentials and exposes only safe machine credential actions", () => {
  const section = readFileSync(
    new URL("../src/features/platform-admin/components/connector-administration-section.tsx", import.meta.url),
    "utf8",
  )

  for (const label of [
    "Criar fonte Questor",
    "Salvar código Questor",
    "CODIGOEMPRESA",
    "Emitir credencial do Connector",
    "Rotacionar",
    "Revogar",
    "Segredo do FINEMP Connector — exibido uma única vez",
  ]) {
    assert.ok(section.includes(label), label)
  }

  assert.match(section, /Usuário, senha, caminho FDB e conexão Firebird continuam somente na máquina local/)
  assert.match(section, /Código da empresa no Questor \(nova fonte\)/)
  assert.match(section, /Não é CNPJ nem senha/)
  assert.match(section, /não é usuário ou senha do Questor\/Firebird/)
  assert.match(section, /Não instale outro Connector/)
  assert.match(section, /Adicionar empresa/i)
  assert.match(section, /ConnectorSyncControl/)
  assert.match(section, /key=\{selectedSource\.id\}/)
  assert.doesNotMatch(section, /type="password"/)
})


test("connector sync control exposes only the currently supported initial mode", () => {
  const section = readFileSync(
    new URL("../src/features/platform-admin/components/connector-sync-control.tsx", import.meta.url),
    "utf8",
  )

  assert.match(section, /requestInitialSyncRun/)
  assert.match(section, /crypto\.randomUUID\(\)/)
  assert.match(section, /type="date"/)
  assert.match(section, /startDate <= endDate/)
  assert.match(section, /Sincronizar agora/)
  assert.match(section, /Aguardando Connector/)
  assert.match(section, /cancelSyncRun\(source\.id, syncRun\.id\)/)
  assert.match(section, /window\.setInterval/)
  assert.match(section, /window\.clearInterval/)
  assert.match(section, /syncRun\.status === "REQUESTED"/)
  assert.match(section, />\s*Cancelar\s*</)
  assert.match(section, /Nesta fase, apenas o modo inicial está suportado/)
  assert.doesNotMatch(section, /mode:\s*"INCREMENTAL"|mode:\s*"RECONCILIATION"/)
  assert.doesNotMatch(section, /localStorage|sessionStorage|console\.(?:log|info|warn|error)/)
})


test("connector onboarding is step-by-step and supports safe secret copy/revocation", () => {
  const section = readFileSync(
    new URL("../src/features/platform-admin/components/connector-administration-section.tsx", import.meta.url),
    "utf8",
  )

  for (const step of [
    "1. Fonte Questor",
    "2. Código da empresa no Questor",
    "3. Credencial do Connector",
    "4. Configurar perfil e sincronizar",
  ]) {
    assert.ok(section.includes(step), step)
  }

  assert.match(section, /navigator\.clipboard\.writeText\(oneTimeSecret\)/)
  assert.match(section, /Copiar segredo/)
  assert.match(section, /ConfirmDialog/)
  assert.doesNotMatch(section, /window\.confirm/)
  assert.match(section, /!hasQuestorCode/)
  assert.match(section, /Informe o código da empresa no Questor antes/)
})


test("connector credential status follows backend expiration semantics", () => {
  const now = Date.parse("2026-12-01T20:00:00Z")
  const active = {
    expiresAt: "2026-12-02T20:00:00Z",
    revokedAt: null,
  }
  const expired = {
    expiresAt: "2026-12-01T19:59:59Z",
    revokedAt: null,
  }
  const revoked = {
    expiresAt: "2027-01-01T00:00:00Z",
    revokedAt: "2026-12-01T19:00:00Z",
  }

  assert.equal(connectorCredentialState(active, now), "ACTIVE")
  assert.equal(connectorCredentialStatus(active, now), "Ativa")
  assert.equal(connectorCredentialBadgeClass(active, now), "badge b-ok")

  assert.equal(connectorCredentialState(expired, now), "EXPIRED")
  assert.equal(connectorCredentialStatus(expired, now), "Expirada")
  assert.equal(connectorCredentialBadgeClass(expired, now), "badge b-gold")

  assert.equal(connectorCredentialState(revoked, now), "REVOKED")
  assert.equal(connectorCredentialStatus(revoked, now), "Revogada")
  assert.equal(connectorCredentialBadgeClass(revoked, now), "badge b-neu")

  assert.equal(
    connectorCredentialState({ expiresAt: "invalid", revokedAt: null }, now),
    "EXPIRED",
  )
})

test("expired connector credential leaves onboarding pending and guides rotation", () => {
  const section = readFileSync(
    new URL("../src/features/platform-admin/components/connector-administration-section.tsx", import.meta.url),
    "utf8",
  )

  assert.match(section, /connectorCredentialState\(credential\) === "ACTIVE"/)
  assert.match(section, /connectorCredentialState\(credential\) === "EXPIRED"/)
  assert.match(section, /Credencial expirada\. Rotacione para renovar o acesso\./)
  assert.match(section, /A credencial desta fonte expirou\./)
  assert.match(section, /Use <b>Rotacionar<\/b>/)
  assert.match(section, /connectorCredentialBadgeClass\(credential\)/)
})


test("connector onboarding exposes the selected source id for Manager setup", () => {
  const section = readFileSync(
    new URL("../src/features/platform-admin/components/connector-administration-section.tsx", import.meta.url),
    "utf8",
  )

  assert.match(section, /ID da fonte FINEMP/)
  assert.match(section, /Copiar ID da fonte/)
  assert.match(section, /navigator\.clipboard\.writeText\(selectedSource\.id\)/)
  assert.match(section, /FINEMP Connector Manager/)
  assert.doesNotMatch(
    section,
    /navigator\.clipboard\.writeText\(selectedSource\.(?:externalReference|cnpj)/,
  )
})


test("accounting source labels stay human-readable without changing API values", () => {
  assert.equal(accountingSourceTypeLabel("QUESTOR"), "Questor")
  assert.equal(accountingSourceTypeLabel("FILE_IMPORT"), "Arquivo")
  assert.equal(accountingSourceConnectionLabel("CONNECTOR"), "FINEMP Connector")
  assert.equal(accountingSourceConnectionLabel("DIRECT"), "Conexão direta")
  assert.equal(accountingSourceConnectionLabel("UPLOAD"), "Envio de arquivo")
})

test("Connector onboarding excludes file-import accounting sources", () => {
  const sources = [
    {
      id: "11111111-1111-1111-1111-111111111111",
      companyId: "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
      type: "FILE_IMPORT",
      externalReference: null,
      active: true,
      connectionMode: "UPLOAD",
    },
    {
      id: "22222222-2222-2222-2222-222222222222",
      companyId: "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
      type: "QUESTOR",
      externalReference: "57",
      active: true,
      connectionMode: "CONNECTOR",
    },
  ]

  assert.deepEqual(
    questorAccountingSources(sources).map((source) => source.id),
    ["22222222-2222-2222-2222-222222222222"],
  )

  const section = readFileSync(
    new URL("../src/features/platform-admin/components/connector-administration-section.tsx", import.meta.url),
    "utf8",
  )
  assert.match(section, /questorAccountingSources\(page\.items\)/)
  assert.match(section, /questorAccountingSources\(sourcePage\.items\)/)
  assert.match(section, /Forma de conexão/)
  assert.match(section, /accountingSourceTypeLabel\(source\.type\)/)
  assert.match(section, /accountingSourceConnectionLabel\(source\.connectionMode\)/)
})


test("Connector onboarding uses the shared friendly SyncRun failure label", () => {
  const control = readFileSync(
    new URL("../src/features/platform-admin/components/connector-sync-control.tsx", import.meta.url),
    "utf8",
  )

  assert.match(control, /syncFailureLabel\(syncRun\.failureCode\)/)
  assert.doesNotMatch(control, /<div className="help">\{syncRun\.failureCode\}<\/div>/)
})


test("connector presence labels stay operational and human-readable", () => {
  const now = Date.parse("2026-12-02T12:00:00Z")

  assert.equal(connectorPresenceStatusLabel("ONLINE"), "Online")
  assert.equal(connectorPresenceStatusLabel("OFFLINE"), "Offline")
  assert.equal(connectorPresenceStatusLabel("NEVER_CONNECTED"), "Nunca conectado")
  assert.equal(connectorPresenceStatusClass("ONLINE"), "badge b-ok")
  assert.equal(connectorPresenceStatusClass("OFFLINE"), "badge b-gold")
  assert.equal(connectorPresenceActivityLabel("POLL"), "Conectado ao FINEMP")
  assert.equal(connectorPresenceActivityLabel("SYNC"), "Sincronizando")
  assert.equal(connectorPresenceSeenLabel(null, now), "Ainda não houve conexão autenticada.")
  assert.equal(
    connectorPresenceSeenLabel("2026-12-02T11:59:31Z", now),
    "Visto agora",
  )
  assert.equal(
    connectorPresenceSeenLabel("2026-12-02T11:55:00Z", now),
    "Visto há 5 min",
  )
})

test("connector onboarding polls sanitized source presence without machine details", () => {
  const section = readFileSync(
    new URL("../src/features/platform-admin/components/connector-administration-section.tsx", import.meta.url),
    "utf8",
  )
  const presence = readFileSync(
    new URL("../src/features/platform-admin/components/connector-presence-card.tsx", import.meta.url),
    "utf8",
  )

  assert.match(section, /ConnectorPresenceCard/)
  assert.match(section, /accountingFirmId=\{accountingFirmId\}/)
  assert.match(section, /accountingSourceId=\{selectedSource\.id\}/)
  assert.match(presence, /getConnectorPresence/)
  assert.match(presence, /window\.setInterval/)
  assert.match(presence, /30_000/)
  assert.match(presence, /window\.clearInterval/)
  assert.doesNotMatch(presence, /hostname|jdbc|fdb|windowsUser|privateIp|token|password/i)
})
