import type {
    BillingOccurrenceReport,
    BillingOccurrenceStatus,
    BillingPeriodMonths,
} from "../types/contract.types.ts"

export const BILLING_PERIODS: readonly BillingPeriodMonths[] = [1, 2, 3, 6, 12]

export const billingPeriodLabel: Record<BillingPeriodMonths, string> = {
    1: "Mensal",
    2: "Bimestral",
    3: "Trimestral",
    6: "Semestral",
    12: "Anual",
}

export const billingStatusLabel: Record<BillingOccurrenceStatus, string> = {
    GENERATED: "Gerada",
    PENDING: "A gerar",
}

export function dueMonthLabel(dueNextMonth: boolean) {
    return dueNextMonth ? "Mês seguinte" : "Mês da competência"
}

/** "2026-11" → "11/2026". */
export function formatCompetence(competence: string) {
    const match = /^(\d{4})-(\d{2})$/.exec(competence)
    return match ? `${match[2]}/${match[1]}` : competence
}

function plural(count: number, one: string, many: string) {
    return `${count} ${count === 1 ? one : many}`
}

/** Texto da confirmação: quantas ocorrências serão criadas, incluindo competências anteriores. */
export function generationConfirmation(report: BillingOccurrenceReport) {
    const total = report.pendingThroughCompetence
    const before = report.pendingBeforeCompetence
    const base = `Serão geradas ${plural(total, "ocorrência de cobrança", "ocorrências de cobrança")} até ${formatCompetence(report.competence)}`
    const earlier = before > 0
        ? `, incluindo ${plural(before, "de competência anterior ainda não gerada", "de competências anteriores ainda não geradas")}`
        : ""
    return `${base}${earlier}. O valor fica congelado na geração: reajustes futuros do contrato não alteram o que já foi gerado.`
}

export function generationResultMessage(created: number, competence: string) {
    if (created === 0) return `Nenhuma ocorrência nova: tudo até ${formatCompetence(competence)} já estava gerado.`
    return `${plural(created, "ocorrência gerada", "ocorrências geradas")} até ${formatCompetence(competence)}.`
}
