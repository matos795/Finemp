import { useQueries, useQuery } from "@tanstack/react-query"
import { useNavigate } from "react-router"
import { apiErrorCode, apiErrorStatus } from "../../../lib/api/api-errors"
import { useAccountingContext } from "../accounting-context"
import {
    getAccountingChart,
    getReadableAccountingSources,
    getTrialBalance,
    searchImportedAccounts,
    type AccountingDre,
} from "../api/accounting-data-api"
import { useCompanySyncStatus, useSessionUserId } from "../hooks/use-accounting-area-queries"
import { lastDayOf } from "../lib/accounting-period"
import { accountingV2Access } from "../lib/accounting-v2"
import {
    accountsCheck,
    chartCheck,
    dreChecks,
    groupChecks,
    syncCheck,
    trialBalanceCheck,
    type DiagnosticCheck,
} from "../lib/base-diagnostics"
import { findAccountingScreenById } from "../lib/accounting-screens"
import { accountingQueryKey } from "../lib/query-keys"

interface PreCloseBaseIssuesPanelProps {
    competence: string
    currentDre: AccountingDre | null
    currentDreLoading: boolean
    currentDreError: unknown
}

function loaded<T>(query: { isLoading: boolean; isError: boolean; error: unknown; data?: T }, enabled: boolean) {
    if (!enabled) return { state: "forbidden" as const }
    if (query.isLoading) return { state: "loading" as const }
    if (query.isError) {
        return apiErrorStatus(query.error) === 403 ? { state: "forbidden" as const } : { state: "error" as const }
    }
    return query.data === undefined ? { state: "loading" as const } : { state: "ok" as const, data: query.data }
}

function CheckList({
    title,
    checks,
    onResolve,
}: {
    title: string
    checks: DiagnosticCheck[]
    onResolve: (screenId: string) => void
}) {
    if (checks.length === 0) return null

    return (
        <div style={{ marginTop: 14 }}>
            <h4 style={{ margin: "0 0 8px" }}>{title}</h4>
            <div className="tbl-wrap">
                <table>
                    <thead>
                        <tr>
                            <th>Verificação</th>
                            <th>Detalhe</th>
                            <th>Situação</th>
                            <th>Onde resolver</th>
                        </tr>
                    </thead>
                    <tbody>
                        {checks.map((check) => {
                            const target = check.resolveScreenId ? findAccountingScreenById(check.resolveScreenId) : null

                            return (
                                <tr key={check.id}>
                                    <td className="wrapcell"><b>{check.label}</b></td>
                                    <td className="wrapcell">{check.detail}</td>
                                    <td>
                                        {check.status === "attention" ? (
                                            <span className="tag pend">Requer atenção</span>
                                        ) : (
                                            <span className="tag est">
                                                {check.status === "no-access" ? "Sem acesso" : check.status === "loading" ? "Verificando" : "Não verificada"}
                                            </span>
                                        )}
                                    </td>
                                    <td>
                                        {target && (
                                            <button type="button" className="btn sq" onClick={() => onResolve(target.id)}>
                                                {target.label}
                                            </button>
                                        )}
                                    </td>
                                </tr>
                            )
                        })}
                    </tbody>
                </table>
            </div>
        </div>
    )
}

/**
 * Pendências de pré-fechamento calculadas apenas com checks oficiais já usados
 * pelo Diagnóstico das Bases. Não declara a competência "pronta para fechar":
 * verificações patrimoniais e de encerramento continuam fora do contrato atual.
 */
export function PreCloseBaseIssuesPanel({
    competence,
    currentDre,
    currentDreLoading,
    currentDreError,
}: PreCloseBaseIssuesPanelProps) {
    const { company, companyGrant } = useAccountingContext()
    const userId = useSessionUserId()
    const navigate = useNavigate()
    const companyId = company?.companyId ?? null
    const permissions = companyGrant?.permissions ?? []
    const access = accountingV2Access(permissions)
    const canDre = permissions.includes("DRE_VIEW")
    const startDate = `${competence}-01`
    const endDate = lastDayOf(competence)

    const accounts = useQuery({
        queryKey: accountingQueryKey(userId, "accounts", companyId, "cfpre-summary"),
        queryFn: () => searchImportedAccounts(companyId as string, { status: null, search: "", page: 0, size: 1 }),
        enabled: companyId !== null && access.chart,
        retry: false,
    })
    const readable = useQuery({
        queryKey: accountingQueryKey(userId, "sources", companyId, "readable", "cfpre-issues"),
        queryFn: () => getReadableAccountingSources(companyId as string),
        enabled: companyId !== null && (access.chart || access.ledger),
        retry: false,
    })
    const activeSources = (readable.data ?? []).filter((source) => source.active)
    const charts = useQueries({
        queries: activeSources.map((source) => ({
            queryKey: accountingQueryKey(userId, "chart", companyId, source.id, "cfpre-issues"),
            queryFn: () =>
                getAccountingChart(companyId as string, { accountingSourceId: source.id, search: "", page: 0, size: 1 }),
            enabled: companyId !== null && access.chart,
            retry: false,
        })),
    })
    const questorSources = activeSources.filter((source) => source.type !== "FILE_IMPORT")
    const balances = useQueries({
        queries: questorSources.map((source) => ({
            queryKey: accountingQueryKey(userId, "trial-balance", companyId, source.id, startDate, endDate, "cfpre-issues"),
            queryFn: () =>
                getTrialBalance(companyId as string, {
                    accountingSourceId: source.id,
                    startDate,
                    endDate,
                    page: 0,
                    size: 1,
                }),
            enabled: companyId !== null && access.ledger,
            retry: false,
        })),
    })
    const sync = useCompanySyncStatus(companyId)

    let dreInput: Parameters<typeof dreChecks>[0]
    if (!canDre) dreInput = { state: "forbidden" }
    else if (currentDreLoading) dreInput = { state: "loading" }
    else if (currentDreError) {
        dreInput =
            apiErrorStatus(currentDreError) === 403
                ? { state: "forbidden" }
                : apiErrorStatus(currentDreError) === 422
                    && apiErrorCode(currentDreError) === "DRE_UNSUPPORTED_NEGATIVE_AMOUNT"
                  ? { state: "negative-amount" }
                  : { state: "error" }
    } else if (currentDre) dreInput = { state: "ok", dre: currentDre }
    else dreInput = { state: "loading" }

    const accountsInput = loaded(accounts, access.chart)
    const readableInput = loaded(readable, access.chart || access.ledger)

    let chartInput: Parameters<typeof chartCheck>[0]
    if (!access.chart) chartInput = { state: "forbidden" }
    else if (readableInput.state !== "ok") chartInput = readableInput
    else if (charts.some((query) => query.isLoading)) chartInput = { state: "loading" }
    else if (charts.some((query) => apiErrorStatus(query.error) === 403)) chartInput = { state: "forbidden" }
    else if (charts.some((query) => query.isError)) chartInput = { state: "error" }
    else {
        chartInput = {
            state: "ok",
            sources: activeSources.map((source, index) => ({
                type: source.type,
                availability: charts[index].data?.availability ?? "IMPORTED_ACCOUNTS_ONLY",
                publishedAt: charts[index].data?.coverage.publishedAt ?? null,
            })),
        }
    }

    let trialInput: Parameters<typeof trialBalanceCheck>[0]
    if (!access.ledger) trialInput = { state: "forbidden" }
    else if (readableInput.state !== "ok") trialInput = readableInput
    else if (balances.some((query) => query.isLoading)) trialInput = { state: "loading" }
    else if (balances.some((query) => apiErrorStatus(query.error) === 403)) trialInput = { state: "forbidden" }
    else if (balances.some((query) => query.isError)) trialInput = { state: "error" }
    else {
        trialInput = {
            state: "ok",
            sources: [
                ...questorSources.map((source, index) => ({
                    type: source.type,
                    availability: balances[index].data?.availability ?? "NOT_PUBLISHED",
                })),
                ...activeSources
                    .filter((source) => source.type === "FILE_IMPORT")
                    .map((source) => ({ type: source.type, availability: "NOT_PUBLISHED" as const })),
            ],
        }
    }

    const syncInput = loaded(sync, true)
    const checks = [
        ...dreChecks(dreInput, startDate, endDate),
        accountsCheck(accountsInput.state === "ok" ? { state: "ok", summary: accountsInput.data.summary } : accountsInput),
        chartCheck(chartInput),
        trialBalanceCheck(trialInput),
        syncCheck(
            syncInput.state === "ok"
                ? { state: "ok", items: syncInput.data.items.map((item) => ({ type: item.type, latestRun: item.latestRun })) }
                : syncInput,
        ),
    ]
    const groups = groupChecks(checks)

    const resolve = (screenId: string) => {
        const target = findAccountingScreenById(screenId)
        if (target) navigate(target.path)
    }

    return (
        <div className="panel">
            <h3>Pendências da base para o pré-fechamento</h3>
            <p className="sub">
                Verificações oficiais da competência selecionada. Este painel não declara o mês pronto para fechar:
                conferências patrimoniais e de encerramento ainda não possuem contrato homologado.
            </p>

            {groups.inconsistencies.length === 0 ? (
                <div className="empty">
                    Nenhuma pendência entre as verificações disponíveis desta competência
                    {groups.notVerified.length > 0 ? "; ainda há verificações que não puderam ser feitas." : "."}
                </div>
            ) : (
                <CheckList title="Requer atenção" checks={groups.inconsistencies} onResolve={resolve} />
            )}

            <CheckList title="Não verificadas" checks={groups.notVerified} onResolve={resolve} />
        </div>
    )
}
