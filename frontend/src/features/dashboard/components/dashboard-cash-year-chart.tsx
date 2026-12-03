import {
    Bar,
    BarChart,
    CartesianGrid,
    Legend,
    ResponsiveContainer,
    Tooltip,
    XAxis,
    YAxis,
} from "recharts"
import type { CashYear } from "../../../lib/api/presentation-client"
import { formatExactCurrency } from "../../../lib/formatters/decimal"
import {
    dashboardCashYearChartData,
    type DashboardCashYearChartPoint,
} from "../lib/dashboard-cash-year-chart"

interface DashboardCashYearChartProps {
    cashYear: CashYear
}

function compactMoneyTick(value: number) {
    return new Intl.NumberFormat("pt-BR", {
        notation: "compact",
        maximumFractionDigits: 1,
    }).format(value)
}

export function DashboardCashYearChart({
    cashYear,
}: DashboardCashYearChartProps) {
    const data = dashboardCashYearChartData(cashYear)

    return (
        <div className="panel">
            <h2>Entradas × saídas — {cashYear.year}</h2>
            <p className="help">
                Valores realizados mensais do snapshot financeiro.
            </p>

            <div
                role="img"
                aria-label={`Gráfico de entradas e saídas realizadas nos 12 meses de ${cashYear.year}`}
                style={{ width: "100%", height: 300 }}
            >
                <ResponsiveContainer width="100%" height="100%">
                    <BarChart
                        data={data}
                        margin={{ top: 12, right: 12, left: 0, bottom: 0 }}
                    >
                        <CartesianGrid stroke="var(--bd)" strokeDasharray="3 3" vertical={false} />
                        <XAxis dataKey="label" stroke="var(--mut)" />
                        <YAxis
                            tickFormatter={compactMoneyTick}
                            stroke="var(--mut)"
                            width={64}
                        />
                        <Tooltip
                            contentStyle={{
                                background: "var(--fd)",
                                border: "1px solid var(--bd)",
                                borderRadius: 8,
                                color: "var(--tx)",
                            }}
                            formatter={(_value, name, item) => {
                                const point = item.payload as DashboardCashYearChartPoint
                                const exact = name === "Entradas"
                                    ? point.realIncome
                                    : point.realExpense
                                return [formatExactCurrency(exact), name]
                            }}
                        />
                        <Legend />
                        <Bar
                            dataKey="plotIncome"
                            name="Entradas"
                            fill="var(--ok)"
                            radius={[4, 4, 0, 0]}
                        />
                        <Bar
                            dataKey="plotExpense"
                            name="Saídas"
                            fill="var(--bad)"
                            radius={[4, 4, 0, 0]}
                        />
                    </BarChart>
                </ResponsiveContainer>
            </div>
        </div>
    )
}
