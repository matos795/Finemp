import { useState } from "react"
import { Link } from "react-router"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Panel } from "../../../components/finemp/panel"
import { QueryError } from "../../../components/finemp/query-error"
import { ApiError } from "../../../lib/api/api-client"
import {
    formatExactCurrency,
    formatExactDecimal,
    formatIsoDate,
    isNegativeExactDecimal,
} from "../../../lib/formatters/decimal"
import { todayIso } from "../../../lib/formatters/local-date"
import { useCompanyAccess } from "../../companies/company-access-context"
import {
    getWorkingCapital,
    getWorkingCapitalSettings,
    updateWorkingCapitalSettings,
} from "../api/reports-api"
import {
    BASE_MONTH_OPTIONS,
    FLEURIET_TYPES,
    buildInformedInventoryUpdate,
    fleurietType,
    inventorySourceLabel,
    isZeroDecimal,
    negateDecimal,
    parseInformedInventoryInput,
    unavailableReasonLabel,
} from "../lib/working-capital-need"
import type { WorkingCapitalSettings } from "../types/working-capital-cycle.types"
import type { WorkingCapitalReport } from "../types/working-capital-need.types"

export function WorkingCapitalPage() {
    const { selectedCompany } = useCompanyAccess()
    return <CompanyWorkingCapital key={selectedCompany?.id ?? "no-company"} />
}

function CompanyWorkingCapital() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const [baseMonths, setBaseMonths] = useState(3)
    const asOf = todayIso()

    const report = useQuery({
        queryKey: ["working-capital", companyId, asOf, baseMonths] as const,
        queryFn: () => getWorkingCapital(companyId!, asOf, baseMonths),
        enabled: Boolean(companyId),
        retry: false,
    })
    const settings = useQuery({
        queryKey: ["working-capital-settings", companyId] as const,
        queryFn: () => getWorkingCapitalSettings(companyId!),
        enabled: Boolean(companyId),
        retry: false,
    })
    const data = report.isError ? undefined : report.data

    return (
        <>
            <div className="filters">
                <div className="f">
                    <label htmlFor="ngMeses">Base para prazos e vendas diárias</label>
                    <select
                        id="ngMeses"
                        value={baseMonths}
                        onChange={(event) => setBaseMonths(Number(event.target.value))}
                    >
                        {BASE_MONTH_OPTIONS.map(([value, label]) => (
                            <option key={value} value={value}>{label}</option>
                        ))}
                    </select>
                </div>
                {companyId && settings.data ? (
                    <InformedInventoryForm
                        key={`${settings.data.version ?? "new"}`}
                        companyId={companyId}
                        settings={settings.data}
                        canManage={hasPermission("FINANCIAL_ENTRY_MANAGE")}
                    />
                ) : null}
                <Link className="btn sec sm" to="/reports/working-capital-cycle">
                    Ver ciclo financeiro
                </Link>
            </div>

            <Panel title="Entenda em 1 minuto">
                <p style={{ lineHeight: 1.6, margin: 0 }}>
                    Toda empresa que vende a prazo, mantém estoque e paga fornecedores precisa de um
                    "dinheiro parado" para girar: é a <b>necessidade de capital de giro (NCG)</b>.
                    Ela é o que está preso em <b>clientes a receber + estoque</b>, menos o que
                    <b> fornecedores, funcionários e impostos ainda vão receber</b>. Se o caixa e os
                    recursos próprios não cobrem a NCG, a diferença vira dívida de curto prazo.
                </p>
            </Panel>

            {report.isError ? (
                <QueryError
                    error={report.error}
                    messages={{
                        400: "Confira a base de cálculo selecionada.",
                        403: "Você precisa de acesso aos lançamentos e às contas bancárias desta empresa.",
                    }}
                    fallback="Não foi possível calcular o capital de giro."
                    onRetry={() => report.refetch()}
                />
            ) : null}
            {report.isPending && report.fetchStatus !== "idle" ? (
                <div className="empty">Calculando…</div>
            ) : null}
            {data ? <WorkingCapitalBody data={data} /> : null}
        </>
    )
}

function WorkingCapitalBody({ data }: { data: WorkingCapitalReport }) {
    const type = fleurietType(data.fleurietType)
    const unavailable = unavailableReasonLabel(data.unavailableReason)
    const empty = isZeroDecimal(data.operatingAssets)
        && isZeroDecimal(data.operatingLiabilities)
        && isZeroDecimal(data.cash)
        && isZeroDecimal(data.dailySales)
    const baseLabel = BASE_MONTH_OPTIONS.find(([value]) => value === data.baseMonths)?.[1].toLowerCase()

    return (
        <>
            {empty ? (
                <div className="empty">
                    Não há títulos em aberto, saldo bancário nem vendas na base selecionada. Cadastre
                    lançamentos e contas para calcular o capital de giro.
                </div>
            ) : null}
            {unavailable ? <div className="alert w">{unavailable}</div> : null}

            <div className="cards">
                <div className="card">
                    <div className="lb">Necessidade de capital de giro</div>
                    <div className={`vl ${isNegativeExactDecimal(data.workingCapitalNeed) ? "pos" : ""}`}>
                        {formatExactCurrency(data.workingCapitalNeed)}
                    </div>
                    <div className="sub">
                        {data.salesDays !== null ? `${formatExactDecimal(data.salesDays)} dias de vendas` : "sem vendas na base"}
                        {data.annualRevenuePercent !== null
                            ? ` · ${data.annualRevenuePercent.replace(".", ",")}% do faturamento anual`
                            : ""}
                    </div>
                </div>
                <div className="card">
                    <div className="lb">Ciclo financeiro</div>
                    <div className="vl">{daysText(data.financialCycleDays)}</div>
                    <div className="sub">
                        estoque {data.inventoryDays ?? 0} + receber {daysOrDash(data.receivablesDays)} − pagar {daysOrDash(data.payablesDays)}
                    </div>
                </div>
                <div className={`card ${data.treasuryBalance !== null && isNegativeExactDecimal(data.treasuryBalance) ? "alerta" : ""}`}>
                    <div className="lb">Saldo de tesouraria</div>
                    <div className={`vl ${data.treasuryBalance === null ? "" : isNegativeExactDecimal(data.treasuryBalance) ? "neg" : "pos"}`}>
                        {data.treasuryBalance === null ? "—" : formatExactCurrency(data.treasuryBalance)}
                    </div>
                    <div className="sub">caixa − dívidas dos próximos 12 meses</div>
                </div>
                <div className={`card ${data.fleurietType !== null && data.fleurietType >= 3 ? "alerta" : ""}`}>
                    <div className="lb">Situação financeira</div>
                    <div className="vl">
                        {type ? (
                            <span className={`badge ${type.tone}`} style={{ fontSize: 16, padding: "4px 10px" }}>
                                {type.label}
                            </span>
                        ) : "—"}
                    </div>
                    <div className="sub">
                        {type ? `tipo ${data.fleurietType} do modelo Fleuriet` : "indisponível"}
                    </div>
                </div>
            </div>

            <div className="grid2">
                <Panel title={`Como chegamos na NCG (${formatIsoDate(data.asOf)})`}>
                    <div className="tblwrap">
                        <table>
                            <tbody>
                                <Line
                                    name="Contas a receber de clientes"
                                    value={data.receivables}
                                    detail={isZeroDecimal(data.overdueReceivables)
                                        ? "vendas emitidas e ainda não recebidas"
                                        : `${formatExactCurrency(data.overdueReceivables)} vencidos`}
                                />
                                <Line
                                    name="(+) Estoque"
                                    value={data.inventory}
                                    detail={inventorySourceLabel(data.inventorySource, data.inventoryDays, formatExactCurrency(data.dailyPurchases))}
                                />
                                <Line name="= Recursos aplicados na operação" value={data.operatingAssets} className="grp" />
                                <Line name="(−) Fornecedores a pagar" value={negateDecimal(data.suppliers)} detail="compras e despesas operacionais em aberto" />
                                <Line name="(−) Salários e encargos a pagar" value={negateDecimal(data.payroll)} />
                                <Line name="(−) Impostos a pagar" value={negateDecimal(data.taxes)} />
                                {isZeroDecimal(data.otherOperating) ? null : (
                                    <Line name="(−) Outras obrigações operacionais" value={negateDecimal(data.otherOperating)} />
                                )}
                                <Line name="= Financiamento da própria operação" value={negateDecimal(data.operatingLiabilities)} className="grp" />
                                <Line name="NECESSIDADE DE CAPITAL DE GIRO (NCG)" value={data.workingCapitalNeed} className="tot" />
                                <Line name="Caixa e bancos" value={data.cash} detail="saldo realizado de todas as contas na data" />
                                <Line
                                    name="(−) Dívidas financeiras até 12 meses"
                                    value={negateDecimal(data.shortTermFinancing)}
                                    detail={data.unavailableReason
                                        ? "somente lançamentos de financiamento; dívidas do Endividamento sem status de parcela"
                                        : "lançamentos de financiamento em aberto"}
                                />
                                <Line name="= SALDO DE TESOURARIA (T)" value={data.treasuryBalance} className="tot" />
                                <Line
                                    name="CAPITAL DE GIRO PRÓPRIO E DE LONGO PRAZO (CDG = NCG + T)"
                                    value={data.permanentWorkingCapital}
                                    className="tot"
                                    detail="recursos permanentes (patrimônio e dívidas longas) que sobram para o giro"
                                />
                            </tbody>
                        </table>
                    </div>
                    <p className="help">
                        Dívidas financeiras com vencimento após 12 meses: {formatExactCurrency(data.longTermFinancing)}.
                    </p>
                </Panel>

                <Panel title="NCG pelo ciclo financeiro">
                    <p className="help" style={{ marginTop: 0 }}>
                        Outra forma de chegar no mesmo número, usando os prazos médios (base: {baseLabel},
                        de {formatIsoDate(data.windowFrom)} a {formatIsoDate(data.asOf)}).
                    </p>
                    <div className="tblwrap">
                        <table>
                            <tbody>
                                <tr>
                                    <td>Vendas por dia × prazo de recebimento</td>
                                    <td className="n">{formatExactCurrency(data.dailySales)} × {daysOrDash(data.receivablesDays)} d</td>
                                </tr>
                                <tr>
                                    <td>(+) Compras por dia × prazo de estocagem</td>
                                    <td className="n">{formatExactCurrency(data.dailyPurchases)} × {data.inventoryDays ?? 0} d</td>
                                </tr>
                                <tr>
                                    <td>(−) Compras por dia × prazo de pagamento</td>
                                    <td className="n">{formatExactCurrency(data.dailyPurchases)} × {daysOrDash(data.payablesDays)} d</td>
                                </tr>
                                <tr className="tot">
                                    <td>= NCG pelo ciclo</td>
                                    <td className="n">{data.cycleWorkingCapital === null ? "—" : formatExactCurrency(data.cycleWorkingCapital)}</td>
                                </tr>
                            </tbody>
                        </table>
                    </div>
                    <p className="help">
                        Pelos saldos em aberto: {formatExactCurrency(data.workingCapitalNeed)}. A diferença vem de
                        salários e impostos a pagar (que não entram nos prazos médios), de atrasos e da
                        sazonalidade das vendas.
                    </p>
                    <h3 style={{ margin: "14px 0 6px" }}>Quanto caixa cada melhoria libera</h3>
                    <div className="tblwrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>Ação</th>
                                    {data.levers.map((lever) => <th key={lever.days} className="n">{lever.days} dias</th>)}
                                </tr>
                            </thead>
                            <tbody>
                                <tr>
                                    <td>Receber dos clientes mais cedo</td>
                                    {data.levers.map((lever) => <td key={lever.days} className="n pos">{formatExactDecimal(lever.receivables)}</td>)}
                                </tr>
                                <tr>
                                    <td>Pagar fornecedores mais tarde</td>
                                    {data.levers.map((lever) => <td key={lever.days} className="n pos">{formatExactDecimal(lever.payables)}</td>)}
                                </tr>
                                <tr>
                                    <td>Girar o estoque mais rápido</td>
                                    {data.levers.map((lever) => (
                                        <td key={lever.days} className="n pos">{lever.inventory === null ? "—" : formatExactDecimal(lever.inventory)}</td>
                                    ))}
                                </tr>
                            </tbody>
                        </table>
                    </div>
                </Panel>
            </div>

            <Panel title="Situação no modelo Fleuriet">
                {type ? (
                    <>
                        <p>
                            <span className={`badge ${type.tone}`} style={{ fontSize: 14 }}>
                                Tipo {data.fleurietType} · {type.label}
                            </span>
                        </p>
                        <p style={{ lineHeight: 1.55 }}>{type.description}</p>
                    </>
                ) : (
                    <p>{unavailable ?? "Tipo indisponível."}</p>
                )}
                <div className="tblwrap">
                    <table>
                        <thead>
                            <tr><th>Tipo</th><th className="n">CDG</th><th className="n">NCG</th><th className="n">T</th><th>Situação</th></tr>
                        </thead>
                        <tbody>
                            {Object.entries(FLEURIET_TYPES).map(([key, item]) => (
                                <tr
                                    key={key}
                                    style={Number(key) === data.fleurietType ? { background: "rgba(240,179,35,.15)" } : undefined}
                                >
                                    <td>{key}</td>
                                    <td className="n">{item.signs[0]}</td>
                                    <td className="n">{item.signs[1]}</td>
                                    <td className="n">{item.signs[2]}</td>
                                    <td><span className={`badge ${item.tone}`}>{item.label}</span></td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            </Panel>
        </>
    )
}

function InformedInventoryForm({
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
        settings.informedInventoryAmount === null ? "" : formatExactDecimal(settings.informedInventoryAmount),
    )
    const parsed = parseInformedInventoryInput(draft)
    const save = useMutation({
        mutationFn: (amount: string | null) =>
            updateWorkingCapitalSettings(companyId, buildInformedInventoryUpdate(settings, amount)),
        onSuccess: (saved) => {
            queryClient.setQueryData(["working-capital-settings", companyId], saved)
            void queryClient.invalidateQueries({ queryKey: ["working-capital", companyId] })
            void queryClient.invalidateQueries({ queryKey: ["working-capital-cycle", companyId] })
        },
    })
    const error = save.error instanceof ApiError && save.error.code === "STALE_VERSION"
        ? "O estoque foi alterado por outra pessoa. Recarregue a página."
        : save.error
            ? "Não foi possível salvar o estoque."
            : !parsed.ok
                ? "Informe um valor maior que zero com até duas casas, ou deixe vazio."
                : null

    return (
        <form
            className="f"
            onSubmit={(event) => {
                event.preventDefault()
                if (parsed.ok && parsed.value !== settings.informedInventoryAmount) save.mutate(parsed.value)
            }}
        >
            <label htmlFor="ngEst">Estoque atual (R$)</label>
            <div style={{ display: "flex", gap: 8 }}>
                <input
                    id="ngEst"
                    inputMode="decimal"
                    placeholder={settings.inventoryDays ? "estimado pelo PME" : "sem estoque"}
                    value={draft}
                    disabled={!canManage || save.isPending}
                    onChange={(event) => setDraft(event.target.value)}
                />
                {canManage ? (
                    <button type="submit" className="btn sm" disabled={!parsed.ok || save.isPending}>
                        {save.isPending ? "Salvando…" : "Salvar"}
                    </button>
                ) : null}
            </div>
            {error ? <div className="alert e">{error}</div> : null}
        </form>
    )
}

function Line({
    name,
    value,
    detail,
    className,
}: {
    name: string
    value: string | null
    detail?: string
    className?: string
}) {
    return (
        <tr className={className}>
            <td>
                {name}
                {detail ? <div className="mut" style={{ fontSize: 12 }}>{detail}</div> : null}
            </td>
            <td className={`n ${value !== null && isNegativeExactDecimal(value) ? "neg" : ""}`}>
                {value === null ? "—" : formatExactDecimal(value)}
            </td>
        </tr>
    )
}

function daysOrDash(value: string | null) {
    return value === null ? "—" : formatExactDecimal(value)
}

function daysText(value: string | null) {
    return value === null ? "—" : `${formatExactDecimal(value)} dias`
}
