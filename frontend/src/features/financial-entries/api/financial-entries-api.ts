import { apiRequest } from "../../../lib/api/api-client.ts"
import {
    WITHOUT_CENTER,
    type FinancialEntryCommandReceipt,
    type FinancialEntryCommandValues,
    type FinancialEntryFilter,
    type FinancialEntryPage,
    type FinancialEntrySettlementValues,
} from "../types/financial-entry.types.ts"

export const FINANCIAL_ENTRIES_PAGE_SIZE = 50

function financialEntriesPath(companyId: string) {
    return `/api/companies/${encodeURIComponent(companyId)}/financial-entries`
}

/**
 * Parâmetros de `listFinancialEntries`. Só envia filtros preenchidos;
 * "Sem centro" vira `withoutCenter=true` (o contrato proíbe combiná-lo
 * com `centerId`).
 */
export function financialEntryQuery(
    filter: FinancialEntryFilter,
    page: number,
    size = FINANCIAL_ENTRIES_PAGE_SIZE,
) {
    const params = new URLSearchParams({
        page: String(page),
        size: String(size),
    })

    const optional: [string, string][] = [
        ["from", filter.from],
        ["to", filter.to],
        ["direction", filter.direction],
        ["status", filter.status],
        ["bankId", filter.bankId],
        ["categoryId", filter.categoryId],
        ["search", filter.search.trim()],
    ]

    for (const [name, value] of optional) {
        if (value) {
            params.set(name, value)
        }
    }

    if (filter.center === WITHOUT_CENTER) {
        params.set("withoutCenter", "true")
    } else if (filter.center) {
        params.set("centerId", filter.center)
    }

    return params
}

/**
 * `GET …/financial-entries` (listFinancialEntries). Filtros, paginação,
 * ordem, valores e situação ficam no servidor.
 */
export function listFinancialEntries(
    companyId: string,
    filter: FinancialEntryFilter,
    page: number,
    signal?: AbortSignal,
): Promise<FinancialEntryPage> {
    return apiRequest<FinancialEntryPage>(
        `${financialEntriesPath(companyId)}?${financialEntryQuery(filter, page)}`,
        { signal },
    )
}

/** `POST …/financial-entries` (createFinancialEntry), com Idempotency-Key. */
export function createFinancialEntry(
    companyId: string,
    values: FinancialEntryCommandValues,
    idempotencyKey: string,
): Promise<FinancialEntryCommandReceipt> {
    return apiRequest<FinancialEntryCommandReceipt>(
        financialEntriesPath(companyId),
        {
            method: "POST",
            headers: { "Idempotency-Key": idempotencyKey },
            body: JSON.stringify({ values }),
        },
    )
}

/**
 * `PUT …/financial-entries/{entryId}` (updateFinancialEntry): substituição
 * completa dos valores com a versão lida (409 STALE_VERSION se mudou).
 */
export function updateFinancialEntry(
    companyId: string,
    entryId: string,
    values: FinancialEntryCommandValues,
    expectedVersion: number,
    idempotencyKey: string,
): Promise<FinancialEntryCommandReceipt> {
    return apiRequest<FinancialEntryCommandReceipt>(
        `${financialEntriesPath(companyId)}/${encodeURIComponent(entryId)}`,
        {
            method: "PUT",
            headers: { "Idempotency-Key": idempotencyKey },
            body: JSON.stringify({ values, expectedVersion }),
        },
    )
}

/**
 * `POST …/financial-entries/{entryId}/settlements` (settleFinancialEntry):
 * registra a baixa com a versão lida. O backend aplica período, vínculo
 * com extrato, auditoria e idempotência.
 */
export function settleFinancialEntry(
    companyId: string,
    entryId: string,
    values: FinancialEntrySettlementValues,
    expectedVersion: number,
    idempotencyKey: string,
): Promise<FinancialEntryCommandReceipt> {
    return apiRequest<FinancialEntryCommandReceipt>(
        `${financialEntriesPath(companyId)}/${encodeURIComponent(entryId)}/settlements`,
        {
            method: "POST",
            headers: { "Idempotency-Key": idempotencyKey },
            body: JSON.stringify({ expectedVersion, values }),
        },
    )
}

/**
 * `POST …/financial-entries/{entryId}/settlement-reversals`
 * (reverseFinancialEntrySettlement): desfaz a baixa. O corpo é só a versão
 * lida; data, valor e conta não são enviados (o backend mantém a conta).
 */
export function reverseFinancialEntrySettlement(
    companyId: string,
    entryId: string,
    expectedVersion: number,
    idempotencyKey: string,
): Promise<FinancialEntryCommandReceipt> {
    return apiRequest<FinancialEntryCommandReceipt>(
        `${financialEntriesPath(companyId)}/${encodeURIComponent(entryId)}/settlement-reversals`,
        {
            method: "POST",
            headers: { "Idempotency-Key": idempotencyKey },
            body: JSON.stringify({ expectedVersion }),
        },
    )
}

/**
 * `DELETE …/financial-entries/{entryId}?expectedVersion=` (#591): exclui o
 * lançamento (e, numa série, as ocorrências seguintes ainda em aberto, decididas
 * pelo backend). A versão vai só na query; não há corpo.
 */
export function deleteFinancialEntry(
    companyId: string,
    entryId: string,
    expectedVersion: number,
    idempotencyKey: string,
): Promise<FinancialEntryCommandReceipt> {
    const query = new URLSearchParams({ expectedVersion: String(expectedVersion) })

    return apiRequest<FinancialEntryCommandReceipt>(
        `${financialEntriesPath(companyId)}/${encodeURIComponent(entryId)}?${query}`,
        {
            method: "DELETE",
            headers: { "Idempotency-Key": idempotencyKey },
        },
    )
}

/** Recibo de `POST …/financial-entry-series/monthly`: ocorrências na ordem do calendário. */
export interface FinancialEntrySeriesReceipt {
    companyId: string
    commandId: string
    seriesId: string
    items: { entryId: string; version?: number }[]
}

/**
 * `POST …/financial-entry-series/monthly` (#607): cria de 2 a 120 lançamentos
 * mensais com os mesmos valores; o backend gera o calendário (documento,
 * competência e vencimento avançam; pagamento só na primeira ocorrência).
 */
export function createMonthlyFinancialEntrySeries(
    companyId: string,
    quantity: number,
    values: FinancialEntryCommandValues,
    idempotencyKey: string,
): Promise<FinancialEntrySeriesReceipt> {
    return apiRequest<FinancialEntrySeriesReceipt>(
        `/api/companies/${encodeURIComponent(companyId)}/financial-entry-series/monthly`,
        {
            method: "POST",
            headers: { "Idempotency-Key": idempotencyKey },
            body: JSON.stringify({ quantity, values }),
        },
    )
}
