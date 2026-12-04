import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Link } from "react-router"
import { Panel } from "../../../components/finemp/panel"
import { QueryError } from "../../../components/finemp/query-error"
import { formatExactCurrency, formatIsoDate } from "../../../lib/formatters/decimal"
import { todayIso } from "../../../lib/formatters/local-date"
import { useCompanyAccess } from "../../companies/company-access-context"
import { getManagerialBalanceSheet } from "../api/managerial-balance-sheet-api"
import type {
    ManagerialBalanceManualAdjustment,
    ManagerialBalanceSheetReport,
    ManagerialBalanceSource,
} from "../types/managerial-balance-sheet.types"

const sourceLabels: Record<ManagerialBalanceSource, string> = {
    BANK_ACCOUNTS: "Caixa e bancos",
    RECEIVABLES: "Contas a receber",
    PAYABLES: "Contas a pagar",
    MANUAL_ADJUSTMENTS: "Complementos patrimoniais",
    ASSETS: "Bens",
    DEBTS: "Endividamento",
    INVENTORY: "Estoque",
}

const groupLabels = {
    OUTROS_CREDITOS: "Outros créditos",
    BENS_DIREITOS: "Bens e direitos",
    OUTRAS_OBRIGACOES_CP: "Outras obrigações — curto prazo",
    OUTRAS_OBRIGACOES_LP: "Outras obrigações — longo prazo",
} as const

export function ManagerialBalanceSheetPage() {
    const { selectedCompany } = useCompanyAccess()

    return (
        <CompanyManagerialBalanceSheet
            key={selectedCompany?.id ?? "no-company"}
        />
    )
}

function CompanyManagerialBalanceSheet() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const canManageAdjustments =
        Boolean(companyId) && hasPermission("FINANCIAL_ENTRY_MANAGE")
    const [asOf, setAsOf] = useState(todayIso())

    const report = useQuery({
        queryKey: ["managerial-balance-sheet", companyId, asOf] as const,
        queryFn: () => getManagerialBalanceSheet(companyId!, asOf),
        enabled: Boolean(companyId && asOf),
        retry: false,
    })

    return (
        <>
            <Panel
                title="Balanço patrimonial gerencial"
                help="Posição gerencial na data-base selecionada. O FINEMP mostra somente fontes que consegue reconstruir com segurança e identifica explicitamente o que ainda está fora da cobertura."
            >
                <div className="filters" data-tutorial-id="balance-date-base">
                    <div className="f">
                        <label htmlFor="managerialBalanceAsOf">Data-base</label>
                        <input
                            id="managerialBalanceAsOf"
                            type="date"
                            value={asOf}
                            onChange={(event) => setAsOf(event.target.value)}
                        />
                    </div>

                    {canManageAdjustments ? (
                        <div className="f">
                            <label>&nbsp;</label>
                            <Link
                                data-tutorial-id="balance-adjustments-link"
                                className="btn"
                                to="/reports/balance/adjustments"
                            >
                                Complementos patrimoniais
                            </Link>
                        </div>
                    ) : null}
                </div>
            </Panel>

            {report.isError ? (
                <QueryError
                    error={report.error}
                    messages={{
                        400: "Confira a data-base informada.",
                        403: "Você não tem acesso ao Balanço desta empresa.",
                    }}
                    fallback="Não foi possível carregar o Balanço gerencial."
                    onRetry={() => report.refetch()}
                />
            ) : null}

            {report.isPending && report.fetchStatus !== "idle" ? (
                <div className="empty">Montando posição patrimonial…</div>
            ) : null}

            {report.data ? (
                <BalanceContent
                    report={report.data}
                    canManageAdjustments={canManageAdjustments}
                />
            ) : null}
        </>
    )
}

function BalanceContent({
    report,
    canManageAdjustments,
}: {
    report: ManagerialBalanceSheetReport
    canManageAdjustments: boolean
}) {
    return (
        <>
            <div className="cards" data-tutorial-id="balance-totals">
                <MetricCard
                    label="Ativo"
                    value={formatExactCurrency(report.totalAssets)}
                    sub={"Data-base " + formatIsoDate(report.asOf)}
                />
                <MetricCard
                    label="Passivo"
                    value={formatExactCurrency(report.totalLiabilities)}
                    sub={"Data-base " + formatIsoDate(report.asOf)}
                />
                <MetricCard
                    label="Patrimônio líquido"
                    value={formatExactCurrency(report.equity)}
                    sub="Calculado pelo backend: Ativo − Passivo"
                />
            </div>

            {report.partial ? (
                <div data-tutorial-id="balance-coverage">
                <Panel
                    title="Cobertura parcial"
                    help="Fonte indisponível não é tratada como zero. O Balanço informa separadamente o que já está coberto e o que ainda depende de outros módulos."
                >
                    <div className="alert">
                        Esta posição é parcial. Use os valores cobertos normalmente,
                        mas considere as fontes abaixo antes de tratar o total como
                        Balanço completo.
                    </div>

                    <div className="tblwrap">
                        <table>
                            <thead>
                                <tr>
                                    <th>Fonte</th>
                                    <th>Situação</th>
                                    <th>Observação</th>
                                </tr>
                            </thead>
                            <tbody>
                                {report.coveredSources.map((source) => (
                                    <tr key={"covered-" + source}>
                                        <td>{sourceLabels[source]}</td>
                                        <td>Coberta</td>
                                        <td>Incluída na posição da data-base.</td>
                                    </tr>
                                ))}
                                {report.partialSources.map((item) => (
                                    <tr key={"partial-" + item.source}>
                                        <td>{sourceLabels[item.source]}</td>
                                        <td>Parcial</td>
                                        <td>
                                            {item.reason}
                                            {item.coverage.length
                                                ? " Cobertura: " + item.coverage.join(", ") + "."
                                                : ""}
                                            {item.unresolvedItems > 0
                                                ? " " + item.unresolvedItems + " item(ns) sem valor conhecido."
                                                : ""}
                                        </td>
                                    </tr>
                                ))}
                                {report.unavailableSources.map((item) => (
                                    <tr key={"missing-" + item.source}>
                                        <td>{sourceLabels[item.source]}</td>
                                        <td>Não disponível</td>
                                        <td>{item.reason}</td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                </Panel>
                </div>
            ) : null}

            <div className="cards" data-tutorial-id="balance-sections">
                <BalanceSection
                    title="Ativo circulante"
                    total={report.currentAssets}
                    rows={[
                        ["Caixa e bancos", report.cashAndBanks, null],
                        [
                            "Contas a receber",
                            report.receivables,
                            String(report.receivableCount) + " título(s) em aberto",
                        ],
                        [
                            "Estoque valorizado",
                            report.inventoryValue,
                            String(report.inventoryValuedProducts) +
                                " produto(s) valorado(s)" +
                                (report.inventoryUnvaluedProducts > 0
                                    ? " · " +
                                      String(report.inventoryUnvaluedProducts) +
                                      " sem custo conhecido"
                                    : ""),
                        ],
                        ["Outros créditos", report.otherCurrentAssets, "Complementos manuais vigentes"],
                    ]}
                />

                <BalanceSection
                    title="Ativo não circulante"
                    total={report.nonCurrentAssets}
                    rows={[
                        [
                            "Bens cadastrados",
                            report.assetBookValue,
                            String(report.assetCount) + " bem(ns) na data-base",
                        ],
                        [
                            "Outros bens e direitos",
                            report.otherNonCurrentAssets,
                            "Complementos manuais vigentes",
                        ],
                    ]}
                />

                <BalanceSection
                    title="Passivo circulante"
                    total={report.currentLiabilities}
                    rows={[
                        [
                            "Contas a pagar",
                            report.payables,
                            String(report.payableCount) + " título(s) em aberto",
                        ],
                        [
                            "Dívidas — curto prazo",
                            report.debtCurrentLiabilities,
                            String(report.debtCurrentInstallments) + " parcela(s) de principal em aberto",
                        ],
                        [
                            "Outras obrigações",
                            report.otherCurrentLiabilities,
                            "Complementos manuais vigentes",
                        ],
                    ]}
                />

                <BalanceSection
                    title="Passivo não circulante"
                    total={report.nonCurrentLiabilities}
                    rows={[
                        [
                            "Dívidas — longo prazo",
                            report.debtNonCurrentLiabilities,
                            String(report.debtNonCurrentInstallments) + " parcela(s) de principal em aberto",
                        ],
                        [
                            "Outras obrigações de longo prazo",
                            report.otherNonCurrentLiabilities,
                            "Complementos manuais vigentes",
                        ],
                    ]}
                />
            </div>

            <ManualAdjustmentsPanel
                rows={report.manualAdjustments}
                canManage={canManageAdjustments}
            />
        </>
    )
}

function BalanceSection({
    title,
    total,
    rows,
}: {
    title: string
    total: string
    rows: Array<[string, string, string | null]>
}) {
    return (
        <div className="card">
            <div className="lb">{title}</div>
            <div className="vl">{formatExactCurrency(total)}</div>
            <div className="sub" style={{ marginTop: 10 }}>
                {rows.map(([label, value, detail]) => (
                    <div key={label} style={{ marginBottom: 8 }}>
                        <b>{label}</b>: {formatExactCurrency(value)}
                        {detail ? <div>{detail}</div> : null}
                    </div>
                ))}
            </div>
        </div>
    )
}

function ManualAdjustmentsPanel({
    rows,
    canManage,
}: {
    rows: ManagerialBalanceManualAdjustment[]
    canManage: boolean
}) {
    return (
        <Panel
            title="Complementos vigentes na data-base"
            help="Itens informados manualmente para fontes patrimoniais que ainda não possuem outra origem operacional no FINEMP."
        >
            {rows.length ? (
                <div className="tblwrap">
                    <table>
                        <thead>
                            <tr>
                                <th>Descrição</th>
                                <th>Grupo</th>
                                <th className="n">Valor</th>
                                <th>Vigência</th>
                            </tr>
                        </thead>
                        <tbody>
                            {rows.map((item) => (
                                <tr key={item.id}>
                                    <td>{item.description}</td>
                                    <td>{groupLabels[item.group]}</td>
                                    <td className="n">
                                        {formatExactCurrency(item.amount)}
                                    </td>
                                    <td>
                                        {formatIsoDate(item.validFrom)} até{" "}
                                        {item.validUntil
                                            ? formatIsoDate(item.validUntil)
                                            : "sem término"}
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            ) : (
                <div className="empty">
                    Nenhum complemento patrimonial vigente nesta data.
                </div>
            )}

            {canManage ? (
                <p className="sub" style={{ marginTop: 12 }}>
                    Use “Complementos patrimoniais” no topo para cadastrar ou
                    ajustar estes itens. A tela do Balanço não altera valores
                    diretamente.
                </p>
            ) : null}
        </Panel>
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
