import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Panel } from "../../../components/finemp/panel"
import { QueryError } from "../../../components/finemp/query-error"
import {
    formatExactCurrency,
    formatExactDecimal,
    formatIsoDate,
} from "../../../lib/formatters/decimal"
import { todayIso } from "../../../lib/formatters/local-date"
import { useCompanyAccess } from "../../companies/company-access-context"
import { ApiError } from "../../../lib/api/api-client"
import {
    getWorkingCapitalCycle,
    getWorkingCapitalCycleEvolution,
    getWorkingCapitalSettings,
    updateWorkingCapitalSettings,
} from "../api/reports-api"
import {
    buildInventoryDaysUpdate,
    inventoryDaysSourceLabel,
    parseInventoryDaysInput,
} from "../lib/working-capital-settings"
import { shiftYearMonth } from "../lib/working-capital-evolution"
import type {
    CycleBand,
    CyclePartner,
    WorkingCapitalCycleEvolutionPoint,
    WorkingCapitalSettings,
} from "../types/working-capital-cycle.types"

const decimalPattern = /^\d+(?:[.,]\d{1,2})?$/

export function WorkingCapitalCyclePage() {
    const { selectedCompany } = useCompanyAccess()
    return (
        <CompanyWorkingCapitalCycle
            key={selectedCompany?.id ?? "no-company"}
        />
    )
}

function CompanyWorkingCapitalCycle() {
    const { selectedCompany } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const today = todayIso()
    const [from, setFrom] = useState(`${today.slice(0, 7)}-01`)
    const [to, setTo] = useState(today)
    const [inventoryDays, setInventoryDays] = useState("")

    const inventoryValid =
        !inventoryDays.trim() || decimalPattern.test(inventoryDays.trim())
    const periodValid = Boolean(from && to && from <= to)

    const report = useQuery({
        queryKey: [
            "working-capital-cycle",
            companyId,
            from,
            to,
            inventoryDays.trim().replace(",", "."),
        ] as const,
        queryFn: () =>
            getWorkingCapitalCycle(
                companyId!,
                from,
                to,
                inventoryDays.trim() || undefined,
            ),
        enabled: Boolean(companyId && periodValid && inventoryValid),
        retry: false,
    })

    const evolutionToMonth = periodValid ? to.slice(0, 7) : ""
    const evolutionFromMonth = evolutionToMonth
        ? shiftYearMonth(evolutionToMonth, -11)
        : ""

    const evolution = useQuery({
        queryKey: [
            "working-capital-cycle",
            companyId,
            "evolution",
            evolutionFromMonth,
            evolutionToMonth,
            inventoryDays.trim().replace(",", "."),
        ] as const,
        queryFn: () =>
            getWorkingCapitalCycleEvolution(
                companyId!,
                evolutionFromMonth,
                evolutionToMonth,
                inventoryDays.trim() || undefined,
            ),
        enabled: Boolean(
            companyId &&
                evolutionFromMonth &&
                evolutionToMonth &&
                inventoryValid,
        ),
        retry: false,
    })

    const data = report.isError ? undefined : report.data

    return (
        <>
            <Panel
                title="Ciclo financeiro e prazos"
                help="PMR e PMP são médias ponderadas pelo valor dos títulos. Títulos pagos usam o prazo real; títulos ainda abertos usam o prazo concedido até o vencimento. Os cálculos são feitos no backend."
            >
                <div className="filters">
                    <div className="f">
                        <label htmlFor="cycleFrom">De</label>
                        <input
                            id="cycleFrom"
                            type="date"
                            value={from}
                            onChange={(event) => setFrom(event.target.value)}
                        />
                    </div>

                    <div className="f">
                        <label htmlFor="cycleTo">Até</label>
                        <input
                            id="cycleTo"
                            type="date"
                            value={to}
                            onChange={(event) => setTo(event.target.value)}
                        />
                    </div>

                    <div className="f">
                        <label htmlFor="cycleInventoryDays">Simular PME (dias)</label>
                        <input
                            id="cycleInventoryDays"
                            inputMode="decimal"
                            maxLength={7}
                            placeholder="Usa o PME da empresa"
                            value={inventoryDays}
                            onChange={(event) => setInventoryDays(event.target.value)}
                        />
                    </div>
                </div>

                {!periodValid ? (
                    <div className="alert e">Confira o período informado.</div>
                ) : null}

                {!inventoryValid ? (
                    <div className="alert e">
                        Informe o PME com até duas casas decimais.
                    </div>
                ) : null}

                <p className="help">
                    Sem simulação, o cálculo usa o PME configurado para a empresa. A
                    simulação vale só para esta consulta e não altera a configuração.
                </p>
            </Panel>

            {companyId ? <CompanyInventoryDays companyId={companyId} /> : null}

            {report.isError ? (
                <QueryError
                    error={report.error}
                    messages={{
                        400: "Confira o período e o PME informado.",
                        403: "Você não tem acesso aos dados financeiros desta empresa.",
                    }}
                    fallback="Não foi possível calcular o ciclo financeiro."
                    onRetry={() => report.refetch()}
                />
            ) : null}

            {report.isPending && report.fetchStatus !== "idle" ? (
                <div className="empty">Calculando…</div>
            ) : null}

            {data ? (
                <>
                    <div
                        className="cards"
                        style={report.isPlaceholderData ? { opacity: 0.6 } : undefined}
                    >
                        <MetricCard
                            label="PMR"
                            value={formatDays(data.receivablesDays)}
                            sub={termSource(data.receivablesRealDays, data.receivableTitles, data.receivedTitles)}
                        />
                        <MetricCard
                            label="PMP"
                            value={formatDays(data.payablesDays)}
                            sub={termSource(data.payablesRealDays, data.payableTitles, data.paidTitles)}
                        />
                        <MetricCard
                            label="PME"
                            value={formatDays(data.inventoryDays)}
                            sub={inventoryDaysSourceLabel(data.inventoryDaysSource)}
                        />
                        <MetricCard
                            label="Ciclo operacional"
                            value={formatDays(data.operatingCycleDays)}
                            sub="PME + PMR"
                        />
                        <MetricCard
                            label="Ciclo financeiro"
                            value={formatDays(data.financialCycleDays)}
                            sub="PME + PMR − PMP"
                        />
                        <MetricCard
                            label="NCG estimada pelo ciclo"
                            value={
                                data.cycleWorkingCapital
                                    ? formatExactCurrency(data.cycleWorkingCapital)
                                    : "—"
                            }
                            sub="Receita diária × ciclo financeiro"
                        />
                        <MetricCard
                            label="Inadimplência"
                            value={formatPercent(data.receivablesAnalytics.overduePercent)}
                            sub={`${formatExactCurrency(data.receivablesAnalytics.overdueAmount)} vencidos · atraso médio ${formatDays(data.receivablesAnalytics.openDelayDays)}`}
                        />
                        <MetricCard
                            label="Pontualidade dos clientes"
                            value={formatPercent(data.receivablesAnalytics.onTimePercent)}
                            sub={`juros recebidos ${formatExactCurrency(data.receivablesAnalytics.interestAmount)}`}
                        />
                        <MetricCard
                            label="Pontualidade nos pagamentos"
                            value={formatPercent(data.payablesAnalytics.onTimePercent)}
                            sub={`juros pagos ${formatExactCurrency(data.payablesAnalytics.interestAmount)}`}
                        />
                    </div>

                    <Panel
                        title="Prazos concedidos × realizados"
                        help="O prazo principal usa o realizado quando existem baixas no período; sem baixas, usa o prazo concedido pelos vencimentos."
                    >
                        <div className="tblwrap">
                            <table>
                                <thead>
                                    <tr>
                                        <th>Indicador</th>
                                        <th className="n">Concedido</th>
                                        <th className="n">Realizado</th>
                                        <th className="n">Principal</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    <tr>
                                        <td>Recebimentos (PMR)</td>
                                        <td className="n">{formatDays(data.receivablesGrantedDays)}</td>
                                        <td className="n">{formatDays(data.receivablesRealDays)}</td>
                                        <td className="n">{formatDays(data.receivablesDays)}</td>
                                    </tr>
                                    <tr>
                                        <td>Pagamentos (PMP)</td>
                                        <td className="n">{formatDays(data.payablesGrantedDays)}</td>
                                        <td className="n">{formatDays(data.payablesRealDays)}</td>
                                        <td className="n">{formatDays(data.payablesDays)}</td>
                                    </tr>
                                </tbody>
                            </table>
                        </div>
                    </Panel>

                    <Panel
                        title="Prazos concedidos por faixa"
                        help="Faixas calculadas sobre os títulos emitidos no período. Valores e quantidades vêm prontos do backend."
                    >
                        <CycleBandsTable
                            receivables={data.receivableBands}
                            payables={data.payableBands}
                        />
                    </Panel>

                    <Panel
                        title="Comportamento das baixas"
                        help="Juros e descontos são a diferença entre o valor efetivamente baixado e o valor nominal. Antecipado significa mais de 2 dias antes do vencimento."
                    >
                        <div className="tblwrap">
                            <table>
                                <thead>
                                    <tr>
                                        <th>Métrica</th>
                                        <th className="n">Recebimentos</th>
                                        <th className="n">Pagamentos</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    <tr><td>Atraso médio</td><td className="n">{formatDays(data.receivablesAnalytics.averageDelayDays)}</td><td className="n">{formatDays(data.payablesAnalytics.averageDelayDays)}</td></tr>
                                    <tr><td>À vista no período</td><td className="n">{formatExactCurrency(data.receivablesAnalytics.sightAmount)}</td><td className="n">{formatExactCurrency(data.payablesAnalytics.sightAmount)}</td></tr>
                                    <tr><td>Antecipados</td><td className="n">{formatAdvance(data.receivablesAnalytics.anticipatedTitles, data.receivablesAnalytics.anticipatedAmount, data.receivablesAnalytics.anticipatedAverageDays)}</td><td className="n">{formatAdvance(data.payablesAnalytics.anticipatedTitles, data.payablesAnalytics.anticipatedAmount, data.payablesAnalytics.anticipatedAverageDays)}</td></tr>
                                    <tr><td>Juros / multas</td><td className="n">{formatExactCurrency(data.receivablesAnalytics.interestAmount)}</td><td className="n">{formatExactCurrency(data.payablesAnalytics.interestAmount)}</td></tr>
                                    <tr><td>Descontos</td><td className="n">{formatExactCurrency(data.receivablesAnalytics.discountAmount)}</td><td className="n">{formatExactCurrency(data.payablesAnalytics.discountAmount)}</td></tr>
                                    <tr><td>Em aberto na data-base</td><td className="n">{formatExactCurrency(data.receivablesAnalytics.openAmount)}</td><td className="n">{formatExactCurrency(data.payablesAnalytics.openAmount)}</td></tr>
                                    <tr><td>Prazo pelo saldo</td><td className="n">{formatDays(data.receivablesAnalytics.balanceTermDays)}</td><td className="n">{formatDays(data.payablesAnalytics.balanceTermDays)}</td></tr>
                                </tbody>
                            </table>
                        </div>
                    </Panel>

                    <Panel
                        title="Prazos por parceiro"
                        help="Top 10 por volume emitido + vencido em aberto. Parceiros sem cadastro continuam visíveis como “Sem cadastro”."
                    >
                        <h3>Clientes</h3>
                        <CyclePartnersTable rows={data.receivablePartners} empty="Nenhum cliente no recorte." />
                        <h3 style={{ marginTop: 18 }}>Fornecedores</h3>
                        <CyclePartnersTable rows={data.payablePartners} empty="Nenhum fornecedor no recorte." />
                    </Panel>
                    <Panel
                        title="Base do cálculo"
                        help="Esta visão não substitui o relatório completo de Capital de giro (NCG/Fleuriet), que permanece separado até suas dependências estarem implementadas."
                    >
                        <div className="tblwrap">
                            <table>
                                <tbody>
                                    <tr>
                                        <td>Período</td>
                                        <td className="n">
                                            {formatIsoDate(data.from)} a {formatIsoDate(data.to)}
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>Dias no período</td>
                                        <td className="n">{data.periodDays}</td>
                                    </tr>
                                    <tr>
                                        <td>Receita diária média</td>
                                        <td className="n">
                                            {formatExactCurrency(data.dailyRevenue)}
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>Compras/despesas operacionais por dia</td>
                                        <td className="n">
                                            {formatExactCurrency(data.dailyPurchases)}
                                        </td>
                                    </tr>
                                </tbody>
                            </table>
                        </div>
                    </Panel>
                </>
            ) : null}

            {evolution.isError ? (
                <QueryError
                    error={evolution.error}
                    messages={{
                        400: "Não foi possível montar a janela histórica.",
                        403: "Você não tem acesso aos dados financeiros desta empresa.",
                    }}
                    fallback="Não foi possível carregar a evolução do ciclo."
                    onRetry={() => evolution.refetch()}
                />
            ) : null}

            {evolution.isPending && evolution.fetchStatus !== "idle" ? (
                <div className="empty">Carregando evolução de 12 meses…</div>
            ) : null}

            {evolution.data ? (
                <CycleEvolutionTable rows={evolution.data.points} />
            ) : null}
        </>
    )
}

function CycleEvolutionTable({ rows }: { rows: WorkingCapitalCycleEvolutionPoint[] }) {
    return (
        <Panel
            title="Evolução dos últimos 12 meses"
            help="Cada linha usa a posição histórica no fim daquele mês. PMR, PMP, PME, ciclos e saldos vêm calculados pelo backend."
        >
            {rows.length ? (
                <div className="tblwrap">
                    <table>
                        <thead>
                            <tr>
                                <th>Mês</th>
                                <th className="n">PMR</th>
                                <th className="n">PMP</th>
                                <th className="n">PME</th>
                                <th className="n">Ciclo op.</th>
                                <th className="n">Ciclo fin.</th>
                                <th className="n">Receber aberto</th>
                                <th className="n">Receber vencido</th>
                                <th className="n">Pagar aberto</th>
                                <th className="n">Pagar vencido</th>
                            </tr>
                        </thead>
                        <tbody>
                            {rows.map((row) => (
                                <tr key={row.month}>
                                    <td>{row.month}</td>
                                    <td className="n">{formatDays(row.receivablesDays)}</td>
                                    <td className="n">{formatDays(row.payablesDays)}</td>
                                    <td className="n">{formatDays(row.inventoryDays)}</td>
                                    <td className="n">{formatDays(row.operatingCycleDays)}</td>
                                    <td className="n">{formatDays(row.financialCycleDays)}</td>
                                    <td className="n">{formatExactCurrency(row.receivablesOpenAmount)}</td>
                                    <td className="n">{formatExactCurrency(row.receivablesOverdueAmount)}</td>
                                    <td className="n">{formatExactCurrency(row.payablesOpenAmount)}</td>
                                    <td className="n">{formatExactCurrency(row.payablesOverdueAmount)}</td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            ) : (
                <div className="empty">Sem dados históricos para exibir.</div>
            )}
        </Panel>
    )
}

function CompanyInventoryDays({ companyId }: { companyId: string }) {
    const { hasPermission } = useCompanyAccess()
    const canManage = hasPermission("FINANCIAL_ENTRY_MANAGE")
    const settings = useQuery({
        queryKey: ["working-capital-settings", companyId] as const,
        queryFn: () => getWorkingCapitalSettings(companyId),
        retry: false,
    })

    if (settings.isError) {
        return (
            <QueryError
                error={settings.error}
                messages={{
                    403: "Você não tem acesso à configuração de capital de giro desta empresa.",
                }}
                fallback="Não foi possível carregar o PME da empresa."
                onRetry={() => settings.refetch()}
            />
        )
    }
    if (!settings.data) {
        return <div className="empty">Carregando PME da empresa…</div>
    }
    return (
        <InventoryDaysForm
            key={`${settings.data.version ?? "new"}`}
            companyId={companyId}
            settings={settings.data}
            canManage={canManage}
        />
    )
}

function InventoryDaysForm({
    companyId,
    settings,
    canManage,
}: {
    companyId: string
    settings: WorkingCapitalSettings
    canManage: boolean
}) {
    const queryClient = useQueryClient()
    const [draft, setDraft] = useState(
        settings.inventoryDays === null ? "" : String(settings.inventoryDays),
    )
    const parsed = parseInventoryDaysInput(draft)
    const changed = parsed.ok && parsed.value !== settings.inventoryDays

    const save = useMutation({
        mutationFn: (inventoryDays: number | null) =>
            updateWorkingCapitalSettings(
                companyId,
                buildInventoryDaysUpdate(settings, inventoryDays),
            ),
        onSuccess: (saved) => {
            queryClient.setQueryData(["working-capital-settings", companyId], saved)
            void queryClient.invalidateQueries({
                queryKey: ["working-capital-cycle", companyId],
            })
        },
    })

    const saveError = save.error instanceof ApiError
        ? save.error.code === "STALE_VERSION"
            ? "O PME foi alterado por outra pessoa. Recarregue a página para ver o valor atual."
            : save.error.status === 403
                ? "Você não tem permissão para alterar o PME desta empresa."
                : save.error.status === 400
                    ? "Informe um número inteiro de 0 a 3650 dias."
                    : "Não foi possível salvar o PME."
        : save.error
            ? "Não foi possível salvar o PME."
            : null

    return (
        <Panel
            title="PME da empresa"
            help="Prazo médio de estocagem usado pelo ciclo financeiro e, depois, pelo Capital de giro. Deixe vazio enquanto não houver um valor definido; 0 significa empresa sem estoque."
        >
            {canManage ? (
                <form
                    className="filters"
                    onSubmit={(event) => {
                        event.preventDefault()
                        if (parsed.ok && changed) save.mutate(parsed.value)
                    }}
                >
                    <div className="f">
                        <label htmlFor="companyInventoryDays">
                            Prazo médio de estocagem (dias)
                        </label>
                        <input
                            id="companyInventoryDays"
                            inputMode="numeric"
                            maxLength={4}
                            placeholder="Não configurado"
                            value={draft}
                            onChange={(event) => setDraft(event.target.value)}
                        />
                    </div>
                    <div className="f">
                        <button
                            type="submit"
                            className="btn"
                            disabled={!parsed.ok || !changed || save.isPending}
                        >
                            {save.isPending ? "Salvando…" : "Salvar PME"}
                        </button>
                    </div>
                </form>
            ) : (
                <p>
                    {settings.inventoryDays === null
                        ? "PME não configurado para esta empresa."
                        : `PME configurado: ${settings.inventoryDays} dia(s).`}
                </p>
            )}
            {canManage && !parsed.ok ? (
                <div className="alert e">Informe um número inteiro de 0 a 3650 dias.</div>
            ) : null}
            {saveError ? <div className="alert e">{saveError}</div> : null}
        </Panel>
    )
}

function formatDays(value: string | null) {
    return value === null ? "—" : `${formatExactDecimal(value)} dias`
}

function formatPercent(value: string | null) {
    return value === null ? "—" : `${formatExactDecimal(value)}%`
}

function formatAdvance(titles: number, amount: string, averageDays: string | null) {
    if (!titles) return "—"
    return `${titles} · ${formatExactCurrency(amount)} · ${formatDays(averageDays)} antes`
}

function CycleBandsTable({
    receivables,
    payables,
}: {
    receivables: CycleBand[]
    payables: CycleBand[]
}) {
    return (
        <div className="tblwrap">
            <table>
                <thead><tr><th>Faixa</th><th className="n">Vendas</th><th className="n">Compras</th></tr></thead>
                <tbody>
                    {receivables.map((band, index) => {
                        const payable = payables[index]
                        return (
                            <tr key={band.label}>
                                <td>{band.label}</td>
                                <td className="n">{band.titles} · {formatExactCurrency(band.amount)}</td>
                                <td className="n">{payable ? `${payable.titles} · ${formatExactCurrency(payable.amount)}` : "—"}</td>
                            </tr>
                        )
                    })}
                </tbody>
            </table>
        </div>
    )
}

function CyclePartnersTable({ rows, empty }: { rows: CyclePartner[]; empty: string }) {
    if (!rows.length) return <div className="empty">{empty}</div>
    return (
        <div className="tblwrap">
            <table>
                <thead>
                    <tr><th>Parceiro</th><th className="n">Volume</th><th className="n">Concedido</th><th className="n">Real</th><th className="n">Atraso</th><th className="n">Vencido aberto</th></tr>
                </thead>
                <tbody>
                    {rows.map((row, index) => (
                        <tr key={row.partnerId ?? `uncatalogued-${index}`}>
                            <td>{row.partnerName || "Sem cadastro"}</td>
                            <td className="n">{formatExactCurrency(row.volume)}</td>
                            <td className="n">{formatDays(row.grantedDays)}</td>
                            <td className="n">{formatDays(row.realDays)}</td>
                            <td className="n">{formatDays(row.averageDelayDays)}</td>
                            <td className="n">{formatExactCurrency(row.overdueOpen)}</td>
                        </tr>
                    ))}
                </tbody>
            </table>
        </div>
    )
}

function termSource(real: string | null, issued: number, settled: number) {
    return real !== null
        ? `realizado · ${settled} baixa(s) no período`
        : `concedido · ${issued} título(s) emitido(s)`
}


function MetricCard({
    label,
    value,
    sub,
}: {
    label: string
    value: string
    sub: string
}) {
    return (
        <div className="card">
            <div className="lb">{label}</div>
            <div className="vl">{value}</div>
            <div className="sub">{sub}</div>
        </div>
    )
}
