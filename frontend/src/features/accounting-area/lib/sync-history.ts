/**
 * Histórico de sincronizações por fonte (#581) sobre os contratos oficiais de
 * SyncRun. Só rótulos e regras já decididas no backend; nada é inferido sobre
 * cobertura ("sincronizado até") nem sobre o Connector.
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */
import type { CompanySyncSource, SyncRunSummary } from "./accounting-period.ts"

export type SyncRunStatus = SyncRunSummary["status"]

export interface SyncRunItem extends SyncRunSummary {
    accountingSourceId: string
    startedAt: string | null
}

export interface SyncRunEventItem {
    id: string
    status: SyncRunStatus
    actorType: "USER" | "SYSTEM" | "CONNECTOR"
    occurredAt: string
    transitionIndex: number
}

export interface SyncAttemptItem {
    id: string
    attemptNumber: number
    status: "RUNNING" | "SUCCEEDED" | "FAILED" | "EXPIRED"
    startedAt: string
    lastRenewedAt: string | null
    leaseExpiresAt: string | null
    finishedAt: string | null
    nextAttemptAt: string | null
    failureCode: string | null
    diagnosticCode: string | null
}

export const SYNC_STATUS_FILTERS: { value: SyncRunStatus | null; label: string }[] = [
    { value: null, label: "Todas" },
    { value: "REQUESTED", label: "Solicitadas" },
    { value: "RUNNING", label: "Em execução" },
    { value: "SUCCEEDED", label: "Concluídas" },
    { value: "FAILED", label: "Com falha" },
    { value: "CANCELLED", label: "Canceladas" },
]

const FAILURE_LABELS: Record<string, string> = {
    INVALID_PAYLOAD: "dados recusados pela validação da base",
    DATA_CONFLICT: "conflito com dados já publicados",
    READ_FAILED: "falha de leitura na origem",
    IDENTITY_MISMATCH: "identidade da empresa na origem não confere",
    PUBLICATION_FAILED: "falha ao publicar os dados",
    LEASE_EXPIRED: "execução interrompida",
    RETRY_LIMIT: "limite de tentativas atingido",
    SOURCE_NOT_AVAILABLE: "fonte indisponível",
    ACCESS_REVOKED: "acesso revogado",
    UNSUPPORTED_MODE: "modo de sincronização não suportado",
    RESOURCE_LIMIT: "volume acima do limite",
}

/** Rótulo neutro com o código cru ao lado; código desconhecido não ganha explicação inventada. */
export function syncFailureLabel(code: string | null | undefined): string {
    if (!code) return ""

    return `${FAILURE_LABELS[code] ?? "falha"} (${code})`
}

const CONFLICT_DIAGNOSTIC_LABELS: Record<string, string> = {
    PAYLOAD_CONFLICT: "payload já publicado diverge",
    ACCOUNT_AUTHORITY_DUPLICATE: "conta duplicada na autoridade da origem",
    EXISTING_ACCOUNT_DUPLICATE: "conta já persistida em duplicidade",
    ACCOUNT_KEY_MISMATCH: "chave da conta diverge",
    ACCOUNT_DESCRIPTION_MISMATCH: "descrição da conta diverge",
    MOVEMENT_IDENTITY_DUPLICATE: "identidade do lançamento está duplicada",
    MOVEMENT_CONTENT_MISMATCH: "conteúdo do lançamento diverge",
    MOVEMENT_ACCOUNT_MISMATCH: "conta do lançamento diverge",
    MOVEMENT_DATE_MISMATCH: "data do lançamento diverge",
    MOVEMENT_AMOUNT_MISMATCH: "valor do lançamento diverge",
    MOVEMENT_HISTORY_MISMATCH: "histórico do lançamento diverge",
    CANONICAL_DATASET_CONFLICT: "dataset contábil publicado diverge",
}

export function conflictDiagnosticLabel(code: string | null | undefined): string {
    if (!code) return ""
    return `${CONFLICT_DIAGNOSTIC_LABELS[code] ?? "diagnóstico de conflito"} (${code})`
}

export function eventActorLabel(actor: SyncRunEventItem["actorType"]): string {
    switch (actor) {
        case "USER":
            return "Usuário"
        case "CONNECTOR":
            return "FINEMP Connector"
        default:
            return "FINEMP"
    }
}

export function attemptStatusLabel(status: SyncAttemptItem["status"]): string {
    switch (status) {
        case "RUNNING":
            return "Em execução"
        case "SUCCEEDED":
            return "Concluída"
        case "FAILED":
            return "Falhou"
        default:
            return "Interrompida (prazo expirado)"
    }
}

/** O backend só cancela execução ainda não iniciada (REQUESTED). */
export function canCancelRun(run: Pick<SyncRunSummary, "status">): boolean {
    return run.status === "REQUESTED"
}

export function cancelRunError(status: number | undefined): string {
    switch (status) {
        case 403:
            return "Seu acesso precisa de QUESTOR_SYNC nesta empresa para cancelar."
        case 404:
            return "Execução não encontrada nesta fonte."
        case 409:
            return "Só é possível cancelar uma execução ainda aguardando o Connector; esta já começou ou terminou."
        default:
            return "Não foi possível cancelar a execução."
    }
}

/** Fontes com SyncRun (a fonte por arquivo tem o próprio histórico em Importar Razão). */
export function syncSourceOptions(items: readonly CompanySyncSource[]): { id: string; label: string }[] {
    return items
        .filter((source) => source.type !== "FILE_IMPORT")
        .map((source) => ({
            id: source.accountingSourceId,
            label: [
                source.type === "QUESTOR" ? "Questor" : source.type,
                source.connectionMode === "CONNECTOR" ? "FINEMP Connector" : "Leitura direta",
                ...(source.active ? [] : ["inativa"]),
            ].join(" · "),
        }))
}
