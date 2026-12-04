import { apiRequest } from "../../../lib/api/api-client.ts"
import type {
    AgingDirection,
    AgingScope,
    OpenTitlePartnerTotalsPage,
    OpenTitlesAging,
    OpenTitlesFilter,
    OpenTitlesPage,
} from "../types/aging.types.ts"
import type { AccountBalancesReport } from "../types/account-balances.types.ts"
import type { MonthlyCashFlowQuery, MonthlyCashFlowStatement } from "../types/cash-flow-statement.types.ts"
import type { CashVsDreReport } from "../types/cash-vs-dre.types.ts"
import type { ConsistencyDiagnosticsReport } from "../types/consistency-diagnostics.types.ts"
import type { ReceivedPaymentsBasis, ReceivedPaymentsByMethodReport } from "../types/received-payments.types.ts"
import type {
    WorkingCapitalCycleReport,
    WorkingCapitalCycleEvolutionReport,
    WorkingCapitalSettings,
    WorkingCapitalSettingsUpdate,
} from "../types/working-capital-cycle.types.ts"
import type { WorkingCapitalReport } from "../types/working-capital-need.types.ts"
import type {
    DailyCashTotals,
    MonthlyCashCategoryTotalsPage,
    MonthlyCashDetailFilter,
    MonthlyCashTitlesPage,
    MonthlyCashTotals,
} from "../types/cash-totals.types.ts"

function reportsPath(companyId: string) {
    return `/api/companies/${encodeURIComponent(companyId)}/financial-reports`
}

/**
 * `GET …/financial-reports/open-titles/aging` (getOpenTitlesAging).
 * Totais e faixas vêm prontos do backend; o frontend só exibe.
 */
export async function getOpenTitlesAging(
    companyId: string,
    direction: AgingDirection,
    asOf: string,
    scope: AgingScope,
    resultCenterId?: string,
): Promise<OpenTitlesAging> {
    const params = new URLSearchParams({ direction, asOf, scope })

    if (resultCenterId) {
        params.set("resultCenterId", resultCenterId)
    }

    return apiRequest<OpenTitlesAging>(
        `${reportsPath(companyId)}/open-titles/aging?${params}`,
    )
}

function openTitlesParams(
    filter: OpenTitlesFilter,
    page: number,
    size: number,
) {
    const params = new URLSearchParams({
        direction: filter.direction,
        asOf: filter.asOf,
        scope: filter.scope,
        page: String(page),
        size: String(size),
    })

    if (filter.band) {
        params.set("band", filter.band)
    }

    if (filter.resultCenterId) {
        params.set("resultCenterId", filter.resultCenterId)
    }

    return params
}

/** Grupo da lista: um parceiro ou os títulos sem parceiro. */
export type OpenTitlesPartnerSelector =
    | { partnerId: string }
    | { unassignedPartner: true }

/**
 * `GET …/financial-reports/open-titles` (listOpenTitlesAsOf).
 * Dias de atraso, faixa e ordem vêm do servidor.
 */
export async function listOpenTitles(
    companyId: string,
    filter: OpenTitlesFilter,
    page: number,
    size: number,
    partner?: OpenTitlesPartnerSelector,
): Promise<OpenTitlesPage> {
    const params = openTitlesParams(filter, page, size)

    if (partner && "partnerId" in partner) {
        params.set("partnerId", partner.partnerId)
    } else if (partner) {
        params.set("unassignedPartner", "true")
    }

    return apiRequest<OpenTitlesPage>(
        `${reportsPath(companyId)}/open-titles?${params}`,
        { cache: "no-store" },
    )
}

/**
 * `GET …/financial-reports/open-titles/by-partner`
 * (listOpenTitlePartnerTotals). Subtotais e contagem vêm do servidor.
 */
export async function listOpenTitlePartnerTotals(
    companyId: string,
    filter: OpenTitlesFilter,
    page: number,
    size: number,
): Promise<OpenTitlePartnerTotalsPage> {
    return apiRequest<OpenTitlePartnerTotalsPage>(
        `${reportsPath(companyId)}/open-titles/by-partner?${openTitlesParams(filter, page, size)}`,
        { cache: "no-store" },
    )
}

/** `GET …/financial-reports/monthly-cash-totals?year=` (getMonthlyCashTotals). */
export async function getMonthlyCashTotals(
    companyId: string,
    year: number,
): Promise<MonthlyCashTotals> {
    const params = new URLSearchParams({ year: String(year) })

    return apiRequest<MonthlyCashTotals>(
        `${reportsPath(companyId)}/monthly-cash-totals?${params}`,
        { cache: "no-store" },
    )
}

/**
 * `GET …/financial-reports/monthly-cash-flow` (#664): linhas, líquidos,
 * saldos, total e média do Fluxo mensal, prontos para exibir.
 */
export async function getMonthlyCashFlowStatement(
    companyId: string,
    query: MonthlyCashFlowQuery,
): Promise<MonthlyCashFlowStatement> {
    const params = new URLSearchParams({
        year: String(query.year),
        fromMonth: String(query.fromMonth),
        toMonth: String(query.toMonth),
        mode: query.mode,
        view: query.view,
    })

    if (query.resultCenterId) {
        params.set("resultCenterId", query.resultCenterId)
    }

    return apiRequest<MonthlyCashFlowStatement>(
        `${reportsPath(companyId)}/monthly-cash-flow?${params}`,
        { cache: "no-store" },
    )
}

/** `GET …/financial-reports/daily-cash-totals?month=YYYY-MM` (getDailyCashTotals). */
export async function getDailyCashTotals(
    companyId: string,
    month: string,
): Promise<DailyCashTotals> {
    const params = new URLSearchParams({ month })

    return apiRequest<DailyCashTotals>(
        `${reportsPath(companyId)}/daily-cash-totals?${params}`,
    )
}

function monthlyDetailParams(
    filter: MonthlyCashDetailFilter,
    page: number,
    size: number,
) {
    const params = new URLSearchParams({
        month: filter.month,
        direction: filter.direction,
        state: filter.state,
        page: String(page),
        size: String(size),
    })

    if (filter.activity) {
        params.set("activity", filter.activity)
    }

    if (filter.categoryId) {
        params.set("categoryId", filter.categoryId)
    }

    if (filter.resultCenterId) {
        params.set("resultCenterId", filter.resultCenterId)
    }

    return params
}

/**
 * `GET …/monthly-cash-totals/by-category` (listMonthlyCashCategoryTotals).
 * Subtotais por categoria somados no servidor.
 */
export async function listMonthlyCashCategoryTotals(
    companyId: string,
    filter: Omit<MonthlyCashDetailFilter, "categoryId">,
    page: number,
    size: number,
): Promise<MonthlyCashCategoryTotalsPage> {
    return apiRequest<MonthlyCashCategoryTotalsPage>(
        `${reportsPath(companyId)}/monthly-cash-totals/by-category?${monthlyDetailParams(filter, page, size)}`,
        { cache: "no-store" },
    )
}

/** `GET …/monthly-cash-totals/titles` (listMonthlyCashTitles). */
export async function listMonthlyCashTitles(
    companyId: string,
    filter: MonthlyCashDetailFilter,
    page: number,
    size: number,
): Promise<MonthlyCashTitlesPage> {
    return apiRequest<MonthlyCashTitlesPage>(
        `${reportsPath(companyId)}/monthly-cash-totals/titles?${monthlyDetailParams(filter, page, size)}`,
        { cache: "no-store" },
    )
}


/** GET …/financial-reports/account-balances. Saldos já vêm derivados do backend. */
export async function getAccountBalances(
    companyId: string,
): Promise<AccountBalancesReport> {
    return apiRequest<AccountBalancesReport>(
        `${reportsPath(companyId)}/account-balances`,
        { cache: "no-store" },
    )
}

/** Receitas efetivamente baixadas, agrupadas pela forma persistida no lançamento. */
export async function getReceivedPaymentsByMethod(
    companyId: string,
    from: string,
    to: string,
    basis: ReceivedPaymentsBasis = "RECEIVED",
): Promise<ReceivedPaymentsByMethodReport> {
    const params = new URLSearchParams({ from, to, basis })

    return apiRequest<ReceivedPaymentsByMethodReport>(
        `${reportsPath(companyId)}/received-by-method?${params}`,
        { cache: "no-store" },
    )
}

/** Compara caixa realizado e DRE operacional do mesmo mês. */
export async function getCashVsOperationalDre(
    companyId: string,
    month: string,
): Promise<CashVsDreReport> {
    const params = new URLSearchParams({ month })

    return apiRequest<CashVsDreReport>(
        `${reportsPath(companyId)}/cash-vs-dre?${params}`,
        { cache: "no-store" },
    )
}


/** PMR/PMP ponderados no backend; PME é parâmetro explícito e não persiste nesta entrega. */
export async function getWorkingCapitalCycle(
    companyId: string,
    from: string,
    to: string,
    inventoryDays?: string,
): Promise<WorkingCapitalCycleReport> {
    const params = new URLSearchParams({ from, to })
    if (inventoryDays?.trim()) {
        params.set("inventoryDays", inventoryDays.trim().replace(",", "."))
    }

    return apiRequest<WorkingCapitalCycleReport>(
        `${reportsPath(companyId)}/working-capital-cycle?${params}`,
        { cache: "no-store" },
    )
}


/** Evolução mensal do Ciclo, sempre calculada no backend por competência. */
export async function getWorkingCapitalCycleEvolution(
    companyId: string,
    fromMonth: string,
    toMonth: string,
    inventoryDays?: string,
): Promise<WorkingCapitalCycleEvolutionReport> {
    const params = new URLSearchParams({ fromMonth, toMonth })
    if (inventoryDays?.trim()) {
        params.set("inventoryDays", inventoryDays.trim().replace(",", "."))
    }

    return apiRequest<WorkingCapitalCycleEvolutionReport>(
        `${reportsPath(companyId)}/working-capital-cycle/evolution?${params}`,
        { cache: "no-store" },
    )
}

/** `GET …/financial-reports/working-capital` — NCG/Fleuriet calculado no backend (#732). */
export async function getWorkingCapital(
    companyId: string,
    asOf: string,
    baseMonths: number,
): Promise<WorkingCapitalReport> {
    const params = new URLSearchParams({ asOf, baseMonths: String(baseMonths) })
    return apiRequest<WorkingCapitalReport>(
        `${reportsPath(companyId)}/working-capital?${params}`,
        { cache: "no-store" },
    )
}

/** `GET …/financial-reports/working-capital-settings` — PME e estoque informado da empresa (#697). */
export async function getWorkingCapitalSettings(
    companyId: string,
): Promise<WorkingCapitalSettings> {
    return apiRequest<WorkingCapitalSettings>(
        `${reportsPath(companyId)}/working-capital-settings`,
        { cache: "no-store" },
    )
}

/** `PUT …/financial-reports/working-capital-settings` — substitui a configuração com versão otimista. */
export async function updateWorkingCapitalSettings(
    companyId: string,
    values: WorkingCapitalSettingsUpdate,
): Promise<WorkingCapitalSettings> {
    return apiRequest<WorkingCapitalSettings>(
        `${reportsPath(companyId)}/working-capital-settings`,
        { method: "PUT", body: JSON.stringify(values) },
    )
}


/** Diagnóstico read-only e de cobertura parcial dos vínculos já implementados. */
export async function getConsistencyDiagnostics(
    companyId: string,
): Promise<ConsistencyDiagnosticsReport> {
    return apiRequest<ConsistencyDiagnosticsReport>(
        `${reportsPath(companyId)}/diagnostics`,
        { cache: "no-store" },
    )
}
