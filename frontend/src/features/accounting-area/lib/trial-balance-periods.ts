/**
 * Períodos de Balancete publicados (#557). Cada período é o snapshot exato que a
 * origem publicou (o período da sincronização): a tela só escolhe entre eles e
 * nunca soma, recorta ou deriva outro período.
 *
 * Módulo sem dependências de runtime: é importado pelos testes node.
 */
import { formatDay } from "./accounting-v2.ts"

export interface TrialBalancePeriod {
    startDate: string
    endDate: string
}

export function trialBalancePeriodKey(period: TrialBalancePeriod): string {
    return `${period.startDate}|${period.endDate}`
}

export function trialBalancePeriodLabel(period: TrialBalancePeriod): string {
    return `${formatDay(period.startDate)} a ${formatDay(period.endDate)}`
}

/**
 * Escolha explícita, se ainda publicada; senão o período que termina no mês da
 * competência, preferindo o que começa no dia 1 desse mês. `periods` vem da API
 * já ordenado (fim decrescente, depois início decrescente). Sem período no mês,
 * devolve `null`: nunca troca por um snapshot de outro mês.
 */
export function pickTrialBalancePeriod(
    periods: readonly TrialBalancePeriod[],
    competence: string,
    chosenKey: string | null,
): TrialBalancePeriod | null {
    if (chosenKey !== null) {
        const chosen = periods.find((period) => trialBalancePeriodKey(period) === chosenKey)
        if (chosen) return chosen
    }

    const inMonth = periods.filter((period) => period.endDate.startsWith(`${competence}-`))

    return inMonth.find((period) => period.startDate === `${competence}-01`) ?? inMonth[0] ?? null
}
