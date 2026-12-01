/**
 * Exportação dos títulos em aberto (#617). Dias de atraso, faixa e valores
 * vêm prontos do servidor; aqui só há formatação para o CSV.
 */
import { buildCsv, decimalTextToCsv } from "../../../lib/export/csv.ts"
import { formatIsoDate } from "../../../lib/formatters/decimal.ts"
import { listOpenTitlePartnerTotals, listOpenTitles } from "../api/reports-api.ts"
import { agingBands } from "./aging-bands.ts"
import { openTitleCenterLabel } from "./open-title-labels.ts"
import type { AgingBandCode, AgingDirection, OpenTitle, OpenTitlesFilter } from "../types/aging.types.ts"

/** Maior página aceita pela API de títulos. */
const EXPORT_PAGE_SIZE = 100

async function loadAll<T>(
    loadPage: (page: number) => Promise<{ items: T[]; totalPages: number }>,
): Promise<T[]> {
    const first = await loadPage(0)
    const rest = await Promise.all(
        Array.from({ length: Math.max(first.totalPages - 1, 0) }, (_, index) => loadPage(index + 1)),
    )

    return [...first.items, ...rest.flatMap((page) => page.items)]
}

/** Todos os títulos do filtro atual e os nomes dos parceiros (subtotais do servidor). */
export async function loadOpenTitlesForExport(companyId: string, filter: OpenTitlesFilter) {
    const [titles, partners] = await Promise.all([
        loadAll((page) => listOpenTitles(companyId, filter, page, EXPORT_PAGE_SIZE)),
        loadAll((page) => listOpenTitlePartnerTotals(companyId, filter, page, EXPORT_PAGE_SIZE)),
    ])
    const partnerNames = new Map<string, string>()

    for (const partner of partners) {
        if (partner.partnerId && partner.partnerName) partnerNames.set(partner.partnerId, partner.partnerName)
    }

    return { titles, partnerNames }
}

function competenceLabel(competence: string): string {
    const match = /^(\d{4})-(\d{2})/.exec(competence)

    return match ? `${match[2]}/${match[1]}` : competence
}

function bandLabel(band: AgingBandCode): string {
    return agingBands.find((definition) => definition.code === band)?.label ?? band
}

export function openTitlesCsv(
    titles: readonly OpenTitle[],
    partnerNames: ReadonlyMap<string, string>,
    isIncome: boolean,
): string {
    return buildCsv(
        [
            isIncome ? "Cliente" : "Fornecedor",
            "Descrição",
            "Documento",
            "Data do documento",
            "Competência",
            "Vencimento",
            "Dias de atraso",
            "Faixa",
            "Centro de resultado",
            "Valor",
        ],
        titles.map((title) => [
            // O nome vem com o título (#619); o subtotal por parceiro cobre API anterior.
            title.partnerName || (title.partnerId ? partnerNames.get(title.partnerId) ?? "" : ""),
            title.description,
            title.documentNumber,
            formatIsoDate(title.documentDate),
            competenceLabel(title.competence),
            formatIsoDate(title.dueDate),
            // Título a vencer vem com dias negativos; na tela aparece "–", aqui 0 dias de atraso.
            { number: String(title.daysLate > 0 ? title.daysLate : 0) },
            bandLabel(title.band),
            openTitleCenterLabel(title) ?? "",
            { number: decimalTextToCsv(title.nominalAmount) },
        ]),
    )
}

export function openTitlesCsvFilename(direction: AgingDirection, asOf: string, band?: AgingBandCode): string {
    const kind = direction === "INCOME" ? "contas-a-receber" : "contas-a-pagar"
    const suffix = band ? `-${band.toLowerCase().replace(/_/g, "-")}` : ""

    return `${kind}-em-aberto-${asOf}${suffix}.csv`
}
