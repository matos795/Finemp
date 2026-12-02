import {
    apiFetch,
    apiRequest,
} from "../../../lib/api/api-client.ts"
import type { PageRequest } from "../../../lib/api/pagination.types.ts"
import type {
    CsvSeparator,
    StatementCandidatePage,
    StatementFileFormat,
    StatementItemFilters,
    StatementItemPage,
    StatementImportReceipt,
    StatementPreview,
    StatementReconciliationReceipt,
    StatementCreateEntryValues,
    StatementPreviewSession,
} from "../types/statement.types.ts"
import { readFileAsBase64 } from "../lib/file-base64.ts"

export function bankAccountStatementPath(
    companyId: string,
    bankId: string,
) {
    return `/api/companies/${encodeURIComponent(companyId)}/bank-accounts/${encodeURIComponent(bankId)}`
}

/**
 * `GET …/bank-accounts/{bankId}/statement-items` (listStatementItems).
 * Filtros, ordem (data decrescente) e paginação ficam no servidor.
 */
export async function listStatementItems(
    companyId: string,
    bankId: string,
    filters: StatementItemFilters,
    pagination: PageRequest,
): Promise<StatementItemPage> {
    const params = new URLSearchParams({
        page: String(pagination.page),
        size: String(pagination.size),
    })

    if (filters.status) {
        params.set("status", filters.status)
    }

    if (filters.from) {
        params.set("from", filters.from)
    }

    if (filters.to) {
        params.set("to", filters.to)
    }

    return apiRequest<StatementItemPage>(
        `${bankAccountStatementPath(companyId, bankId)}/statement-items?${params}`,
    )
}

/**
 * `POST …/statement-previews` (previewBankStatement): análise temporária,
 * sem gravar, conciliar nem baixar. Devolve a prévia e o SHA-256 do
 * arquivo (X-Statement-SHA256), exigido na confirmação.
 */
export async function previewStatement(
    companyId: string,
    bankId: string,
    file: File,
    format: StatementFileFormat,
    separator?: CsvSeparator,
): Promise<StatementPreviewSession> {
    const params = new URLSearchParams({ format })

    if (format === "CSV" && separator) {
        params.set("separator", separator)
    }

    const response = await apiFetch(
        `${bankAccountStatementPath(companyId, bankId)}/statement-previews?${params}`,
        {
            method: "POST",
            headers: {
                "Content-Type": "application/octet-stream",
            },
            body: file,
        },
    )

    const preview = (await response.json()) as StatementPreview

    return {
        companyId,
        bankId,
        file,
        format,
        separator: format === "CSV" ? separator : undefined,
        sha256: response.headers.get("X-Statement-SHA256") ?? "",
        preview,
    }
}

export interface StatementImportRequest {
    session: StatementPreviewSession
    selectedRows: number[]
    idempotencyKey: string
}

/**
 * `POST …/statement-imports` (confirmBankStatementImport). O servidor
 * confere o SHA, reprocessa o arquivo e grava só as linhas escolhidas;
 * não baixa nem concilia (D2/D3). As três confirmações são do usuário.
 */
export async function confirmStatementImport(
    companyId: string,
    { session, selectedRows, idempotencyKey }: StatementImportRequest,
): Promise<StatementImportReceipt> {
    const fileBase64 = await readFileAsBase64(session.file)

    return apiRequest<StatementImportReceipt>(
        `${bankAccountStatementPath(companyId, session.bankId)}/statement-imports`,
        {
            method: "POST",
            headers: {
                "Idempotency-Key": idempotencyKey,
            },
            body: JSON.stringify({
                format: session.format,
                ...(session.format === "CSV" ? { separator: session.separator } : {}),
                fileBase64,
                fileSha256: session.sha256,
                selectedRows,
                accountConfirmed: true,
                currencyConfirmed: true,
                warningsConfirmed: true,
            }),
        },
    )
}

/**
 * `GET /api/companies/{companyId}/statement-items/{statementId}/candidates`.
 * Só consulta: a regra (sinal, diferença, prazos e ordem) é do servidor;
 * nada é conciliado nem baixado (D3).
 */
export async function listStatementCandidates(
    companyId: string,
    statementId: string,
    pagination: PageRequest,
): Promise<StatementCandidatePage> {
    const params = new URLSearchParams({
        page: String(pagination.page),
        size: String(pagination.size),
    })

    return apiRequest<StatementCandidatePage>(
        `/api/companies/${encodeURIComponent(companyId)}/statement-items/${encodeURIComponent(statementId)}/candidates?${params}`,
    )
}

export interface StatementIgnoreReceipt {
    companyId: string
    itemId: string
    commandId: string
    version: number
    auditEventId: string
}

/**
 * `POST …/statement-items/{statementId}/ignore` (ignoreStatementItem):
 * marca o movimento pendente como ignorado, com a versão atual. Não
 * altera lançamento, baixa ou saldo.
 */
export async function ignoreStatementItem(
    companyId: string,
    statementId: string,
    expectedVersion: number,
    idempotencyKey: string,
): Promise<StatementIgnoreReceipt> {
    return apiRequest<StatementIgnoreReceipt>(
        `/api/companies/${encodeURIComponent(companyId)}/statement-items/${encodeURIComponent(statementId)}/ignore`,
        {
            method: "POST",
            headers: {
                "Idempotency-Key": idempotencyKey,
            },
            body: JSON.stringify({ expectedVersion }),
        },
    )
}

/**
 * `POST …/statement-items/{statementId}/ignore-reversals` (#670): volta para
 * pendente um movimento ignorado, com a versão atual. Não toca em conciliações.
 */
export async function restoreIgnoredStatementItem(
    companyId: string,
    statementId: string,
    expectedVersion: number,
    idempotencyKey: string,
): Promise<StatementIgnoreReceipt> {
    return apiRequest<StatementIgnoreReceipt>(
        `/api/companies/${encodeURIComponent(companyId)}/statement-items/${encodeURIComponent(statementId)}/ignore-reversals`,
        {
            method: "POST",
            headers: {
                "Idempotency-Key": idempotencyKey,
            },
            body: JSON.stringify({ expectedVersion }),
        },
    )
}

export async function reconcileStatementItem(
    companyId: string,
    statementId: string,
    expectedStatementVersion: number,
    entryId: string,
    expectedEntryVersion: number,
    idempotencyKey: string,
): Promise<StatementReconciliationReceipt> {
    return apiRequest<StatementReconciliationReceipt>(
        `/api/companies/${encodeURIComponent(companyId)}/statement-items/${encodeURIComponent(statementId)}/reconcile`,
        {
            method: "POST",
            headers: {
                "Idempotency-Key": idempotencyKey,
            },
            body: JSON.stringify({
                expectedStatementVersion,
                entryId,
                expectedEntryVersion,
            }),
        },
    )
}

/**
 * `POST …/statement-items/{statementId}/unreconcile` (#698): desfaz só o vínculo
 * do movimento conciliado com o lançamento e o devolve para pendente. O
 * lançamento, a baixa e os saldos ficam como estão (decisão da #197).
 */
export async function unreconcileStatementItem(
    companyId: string,
    statementId: string,
    expectedStatementVersion: number,
    entryId: string,
    idempotencyKey: string,
): Promise<StatementReconciliationReceipt> {
    return apiRequest<StatementReconciliationReceipt>(
        `/api/companies/${encodeURIComponent(companyId)}/statement-items/${encodeURIComponent(statementId)}/unreconcile`,
        {
            method: "POST",
            headers: {
                "Idempotency-Key": idempotencyKey,
            },
            body: JSON.stringify({
                expectedStatementVersion,
                entryId,
            }),
        },
    )
}

export async function createEntryFromStatement(
    companyId: string,
    statementId: string,
    expectedStatementVersion: number,
    values: StatementCreateEntryValues,
    idempotencyKey: string,
): Promise<StatementReconciliationReceipt> {
    return apiRequest<StatementReconciliationReceipt>(
        `/api/companies/${encodeURIComponent(companyId)}/statement-items/${encodeURIComponent(statementId)}/create-entry`,
        {
            method: "POST",
            headers: {
                "Idempotency-Key": idempotencyKey,
            },
            body: JSON.stringify({
                expectedStatementVersion,
                values,
            }),
        },
    )
}

