/**
 * Exportação do filtro atual de Lançamentos (#662). Situação, valor efetivo
 * e classificação vêm do servidor; aqui só há formatação para o CSV.
 */
import { buildCsv, decimalTextToCsv } from "../../../lib/export/csv.ts"
import { formatIsoDate } from "../../../lib/formatters/decimal.ts"
import { apiRequest } from "../../../lib/api/api-client.ts"
import { financialEntryQuery } from "../api/financial-entries-api.ts"
import type { FinancialEntry, FinancialEntryFilter, FinancialEntryPage } from "../types/financial-entry.types.ts"

/** Maior página aceita por `GET …/financial-entries`. */
const EXPORT_PAGE_SIZE = 100

/** Acima disso o arquivo pesaria demais para o navegador: pede-se um filtro menor. */
export const ENTRIES_EXPORT_LIMIT = 5000

export class EntriesExportTooLargeError extends Error {
    readonly total: number

    constructor(total: number) {
        super(`Filtro com ${total} lançamentos; o limite por arquivo é ${ENTRIES_EXPORT_LIMIT}.`)
        this.total = total
    }
}

function loadPage(companyId: string, filter: FinancialEntryFilter, page: number) {
    return apiRequest<FinancialEntryPage>(
        `/api/companies/${encodeURIComponent(companyId)}/financial-entries?${financialEntryQuery(filter, page, EXPORT_PAGE_SIZE)}`,
    )
}

export async function loadFinancialEntriesForExport(
    companyId: string,
    filter: FinancialEntryFilter,
): Promise<FinancialEntry[]> {
    const first = await loadPage(companyId, filter, 0)

    if (first.totalItems > ENTRIES_EXPORT_LIMIT) {
        throw new EntriesExportTooLargeError(first.totalItems)
    }

    const rest = await Promise.all(
        Array.from({ length: Math.max(first.totalPages - 1, 0) }, (_, index) => loadPage(companyId, filter, index + 1)),
    )

    return [...first.items, ...rest.flatMap((page) => page.items)]
}

function statusLabel(entry: FinancialEntry): string {
    if (entry.status === "PAID") return entry.values.direction === "INCOME" ? "Recebido" : "Pago"
    if (entry.status === "OVERDUE") return "Vencido"
    return "Em aberto"
}

function competenceLabel(competence: string): string {
    const match = /^(\d{4})-(\d{2})/.exec(competence)

    return match ? `${match[2]}/${match[1]}` : competence
}

function join(code: string | undefined, name: string | undefined, separator: string): string {
    if (!name) return ""

    return code ? `${code}${separator}${name}` : name
}

export function financialEntriesCsv(entries: readonly FinancialEntry[]): string {
    return buildCsv(
        [
            "Tipo",
            "Descrição",
            "Cliente/Fornecedor",
            "Categoria",
            "Conta",
            "Centro de resultado",
            "Competência",
            "Vencimento",
            "Pagamento",
            "Situação",
            "Valor nominal",
            "Valor efetivo",
            "Documento",
            "Fixo/Variável",
        ],
        entries.map((entry) => [
            entry.values.direction === "INCOME" ? "Receita" : "Despesa",
            entry.values.description,
            entry.labels.partnerName ?? "",
            join(entry.labels.categoryCode, entry.labels.categoryName, " "),
            entry.labels.bankName ?? "",
            join(entry.labels.centerCode, entry.labels.centerName, " — "),
            competenceLabel(entry.values.competence),
            formatIsoDate(entry.values.dueDate),
            entry.values.paymentDate ? formatIsoDate(entry.values.paymentDate) : "",
            statusLabel(entry),
            { number: decimalTextToCsv(entry.values.nominalAmount) },
            { number: decimalTextToCsv(entry.effectiveAmount) },
            entry.values.documentNumber,
            entry.effectiveCostBehavior === "VARIABLE" ? "Variável" : "Fixo",
        ]),
    )
}

export function financialEntriesCsvFilename(filter: FinancialEntryFilter, today: string): string {
    if (filter.from && filter.to) return `lancamentos-${filter.from}-a-${filter.to}.csv`
    if (filter.from) return `lancamentos-desde-${filter.from}.csv`
    if (filter.to) return `lancamentos-ate-${filter.to}.csv`

    return `lancamentos-${today}.csv`
}
