import { apiRequest } from "../../../lib/api/api-client.ts"
import type { AccountingPortfolio, OrganizationAccess } from "../lib/accounting-access.ts"
import type { CompanySyncStatus } from "../lib/accounting-period.ts"
import type { SyncAttemptItem, SyncRunEventItem, SyncRunItem, SyncRunStatus } from "../lib/sync-history.ts"

/** GET /api/auth/organization-access: contabilidades de que o usuário da sessão é membro. */
export function getOrganizationAccess(): Promise<OrganizationAccess> {
    return apiRequest<OrganizationAccess>("/api/auth/organization-access")
}

/**
 * GET /api/auth/accounting-portfolio (#435): hierarquia navegável do usuário
 * da sessão. Não concede acesso a dados: esses seguem /api/auth/me.
 */
export function getAccountingPortfolio(): Promise<AccountingPortfolio> {
    return apiRequest<AccountingPortfolio>("/api/auth/accounting-portfolio")
}

/** GET /api/companies/{companyId}/accounting-sources (#440): exige QUESTOR_SYNC na empresa. */
export function getCompanySyncStatus(companyId: string): Promise<CompanySyncStatus> {
    return apiRequest<CompanySyncStatus>(`/api/companies/${encodeURIComponent(companyId)}/accounting-sources`)
}

/**
 * POST /api/accounting-sources/{id}/sync-runs: registra a intenção de
 * sincronização INITIAL (idempotente pela chave). Exige QUESTOR_SYNC.
 */
export function requestSourceSync(sourceId: string, startDate: string, endDate: string, idempotencyKey: string) {
    return apiRequest<unknown>(`/api/accounting-sources/${encodeURIComponent(sourceId)}/sync-runs`, {
        method: "POST",
        headers: { "Idempotency-Key": idempotencyKey },
        body: JSON.stringify({ mode: "INITIAL", startDate, endDate }),
    })
}

export interface SyncPage<T> {
    items: T[]
    page: number
    size: number
    totalItems: number
    totalPages: number
}

/** GET /api/accounting-sources/{id}/sync-runs (#581): histórico paginado, mais recente primeiro. Exige QUESTOR_SYNC. */
export function listSourceSyncRuns(
    sourceId: string,
    filters: { status: SyncRunStatus | null; page: number; size: number },
) {
    const params = new URLSearchParams()

    if (filters.status) params.set("status", filters.status)
    params.set("page", String(filters.page))
    params.set("size", String(filters.size))

    return apiRequest<SyncPage<SyncRunItem>>(`/api/accounting-sources/${encodeURIComponent(sourceId)}/sync-runs?${params}`)
}

/** GET .../sync-runs/{runId}/events: transições de status da execução. */
export function listSyncRunEvents(sourceId: string, runId: string, page = 0, size = 100) {
    return apiRequest<SyncPage<SyncRunEventItem>>(
        `/api/accounting-sources/${encodeURIComponent(sourceId)}/sync-runs/${encodeURIComponent(runId)}/events?page=${page}&size=${size}`,
    )
}

/** GET .../sync-runs/{runId}/attempts: tentativas do Connector. */
export function listSyncRunAttempts(sourceId: string, runId: string, page = 0, size = 100) {
    return apiRequest<SyncPage<SyncAttemptItem>>(
        `/api/accounting-sources/${encodeURIComponent(sourceId)}/sync-runs/${encodeURIComponent(runId)}/attempts?page=${page}&size=${size}`,
    )
}

/** DELETE .../sync-runs/{runId}: o backend só cancela execução REQUESTED (409 nos demais casos). */
export function cancelSyncRun(sourceId: string, runId: string) {
    return apiRequest<void>(
        `/api/accounting-sources/${encodeURIComponent(sourceId)}/sync-runs/${encodeURIComponent(runId)}`,
        { method: "DELETE" },
    )
}
