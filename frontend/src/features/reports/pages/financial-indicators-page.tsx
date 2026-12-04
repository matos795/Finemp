import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Panel } from "../../../components/finemp/panel"
import { QueryError } from "../../../components/finemp/query-error"
import {
    formatExactCurrency,
    formatPreciseDecimal,
    formatIsoDate,
} from "../../../lib/formatters/decimal"
import { todayIso } from "../../../lib/formatters/local-date"
import { useCompanyAccess } from "../../companies/company-access-context"
import { getFinancialIndicators } from "../api/financial-indicators-api"
import type { FinancialIndicatorsReport } from "../types/financial-indicators.types"

const months = [
    "Janeiro",
    "Fevereiro",
    "Março",
    "Abril",
    "Maio",
    "Junho",
    "Julho",
    "Agosto",
    "Setembro",
    "Outubro",
    "Novembro",
    "Dezembro",
]

export function FinancialIndicatorsPage() {
    const { selectedCompany } = useCompanyAccess()

    return (
        <CompanyFinancialIndicators
            key={selectedCompany?.id ?? "no-company"}
        />
    )
}

function CompanyFinancialIndicators() {
    const { selectedCompany } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const today = todayIso()
    const [yearText, setYearText] = useState(today.slice(0, 4))
    const [throughMonthText, setThroughMonthText] = useState(
        String(Number(today.slice(5, 7))),
    )

    const year = Number(yearText)
    const throughMonth = Number(throughMonthText)
    const validPeriod =
        Number.isInteger(year) &&
        year >= 1 &&
        year <= 9999 &&
        Number.isInteger(throughMonth) &&
        throughMonth >= 1 &&
        throughMonth <= 12

    const report = useQuery({
        queryKey: [
            "financial-indicators",
            companyId,
            year,
            throughMonth,
        ] as const,
        queryFn: () =>
            getFinancialIndicators(companyId!, year, throughMonth),
        enabled: Boolean(companyId && validPeriod),
        retry: false,
    })

    return (
        <>
            <Panel
                title="Indicadores financeiros"
                help="Indicadores derivados das fontes oficiais do FINEMP. A DRE considera janeiro até o mês escolhido; o Balanço usa o último dia desse mês."
            >
                <div className="filters">
                    <div className="f">
                        <label htmlFor="financialIndicatorsYear">Ano</label>
                        <input
                            id="financialIndicatorsYear"
                            inputMode="numeric"
                            value={yearText}
                            onChange={(event) => setYearText(event.target.value)}
                        />
                    </div>

                    <div className="f">
                        <label htmlFor="financialIndicatorsMonth">
                            Acumulado até
                        </label>
                        <select
                            id="financialIndicatorsMonth"
                            value={throughMonthText}
                            onChange={(event) =>
                                setThroughMonthText(event.target.value)
                            }
                        >
                            {months.map((label, index) => (
                                <option key={label} value={String(index + 1)}>
                                    {label}
                                </option>
                            ))}
                        </select>
                    </div>
                </div>

                {!validPeriod ? (
                    <div className="alert">
                        Informe um ano válido entre 1 e 9999.
                    </div>
                ) : null}
            </Panel>

            {report.isError ? (
                <QueryError
                    error={report.error}
                    messages={{
                        400: "Confira o ano e o mês selecionados.",
                        403: "Você precisa de acesso ao Balanço e aos lançamentos financeiros desta empresa.",
                    }}
                    fallback="Não foi possível carregar os indicadores financeiros."
                    onRetry={() => report.refetch()}
                />
            ) : null}

            {report.isPending && report.fetchStatus !== "idle" ? (
                <div className="empty">Calculando indicadores…</div>
            ) : null}

            {report.data ? <IndicatorsContent report={report.data} /> : null}
        </>
    )
}

function IndicatorsContent({ report }: { report: FinancialIndicatorsReport }) {
    return (
        <>
            <div className="cards">
                <MetricCard
                    label="Liquidez corrente"
                    value={formatRatio(report.currentLiquidity)}
                    sub="Ativo circulante ÷ Passivo circulante"
                />
                <MetricCard
                    label="Liquidez imediata"
                    value={formatRatio(report.immediateLiquidity)}
                    sub="Caixa e bancos ÷ Passivo circulante"
                />
                <MetricCard
                    label="Liquidez geral"
                    value={formatRatio(report.generalLiquidity)}
                    sub="Ativo total ÷ Passivo total"
                />
                <MetricCard
                    label="Liquidez seca"
                    value={formatRatio(report.quickLiquidity)}
                    sub="(Ativo circulante − Estoque) ÷ Passivo circulante"
                />
                <MetricCard
                    label="Endividamento"
                    value={formatPercent(report.debtPercent)}
                    sub="Passivo total ÷ Ativo total"
                />
                <MetricCard
                    label="Exigível LP / PL"
                    value={formatPercent(report.longTermDebtToEquityPercent)}
                    sub="Passivo não circulante ÷ Patrimônio líquido"
                />
                <MetricCard
                    label="Capital circulante líquido"
                    value={formatExactCurrency(report.workingCapital)}
                    sub="Ativo circulante − Passivo circulante"
                />
                <MetricCard
                    label="Composição do endividamento"
                    value={formatPercent(report.debtCompositionPercent)}
                    sub="Passivo circulante ÷ Passivo total"
                />
                <MetricCard
                    label="Imobilização do PL"
                    value={formatPercent(report.fixedAssetToEquityPercent)}
                    sub="Ativo não circulante ÷ Patrimônio líquido"
                />
                <MetricCard
                    label="ROA"
                    value={formatPercent(report.roaPercent)}
                    sub="Resultado líquido ÷ Ativo total"
                />
                <MetricCard
                    label="ROE"
                    value={formatPercent(report.roePercent)}
                    sub="Resultado líquido ÷ Patrimônio líquido"
                />
            </div>

            {report.partial ? (
                <div className="alert i">
                    Estes indicadores herdam a cobertura parcial do Balanço e da
                    DRE operacional. Liquidez seca também depende da parcela do
                    estoque que o FINEMP consegue valorar. Eles são calculados
                    somente com as fontes atualmente cobertas pelo FINEMP.
                </div>
            ) : null}

            <Panel
                title="Base dos cálculos"
                help="Os valores abaixo vêm do backend. A tela não recalcula nenhum indicador financeiro."
            >
                <p className="sub">
                    Posição patrimonial em {formatIsoDate(report.asOf)} · DRE
                    acumulada de janeiro até {months[report.throughMonth - 1]} de{" "}
                    {report.year}.
                </p>

                <div className="tblwrap">
                    <table>
                        <thead>
                            <tr>
                                <th>Base</th>
                                <th className="n">Valor</th>
                            </tr>
                        </thead>
                        <tbody>
                            <BasisRow
                                label="Ativo circulante"
                                value={report.currentAssets}
                            />
                            <BasisRow
                                label="Passivo circulante"
                                value={report.currentLiabilities}
                            />
                            <BasisRow
                                label="Caixa e bancos"
                                value={report.cashAndBanks}
                            />
                            <BasisRow
                                label="Estoque valorizado"
                                value={report.inventoryValue}
                            />
                            <BasisRow
                                label="Ativo não circulante"
                                value={report.nonCurrentAssets}
                            />
                            <BasisRow
                                label="Passivo não circulante"
                                value={report.nonCurrentLiabilities}
                            />
                            <BasisRow
                                label="Passivo total"
                                value={report.totalLiabilities}
                            />
                            <BasisRow
                                label="Resultado líquido acumulado"
                                value={report.netResult}
                            />
                            <BasisRow
                                label="Ativo total"
                                value={report.totalAssets}
                            />
                            <BasisRow
                                label="Patrimônio líquido"
                                value={report.equity}
                            />
                        </tbody>
                    </table>
                </div>
            </Panel>
        </>
    )
}

function BasisRow({ label, value }: { label: string; value: string }) {
    return (
        <tr>
            <td>{label}</td>
            <td className="n">{formatExactCurrency(value)}</td>
        </tr>
    )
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

function formatRatio(value: string | null) {
    return value === null ? "—" : `${formatPreciseDecimal(value)}×`
}

function formatPercent(value: string | null) {
    return value === null ? "—" : `${formatPreciseDecimal(value)}%`
}
