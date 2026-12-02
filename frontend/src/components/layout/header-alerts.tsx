import { useState } from "react"
import { useQueries } from "@tanstack/react-query"
import { Link } from "react-router"
import { Modal } from "../finemp/modal"
import { apiErrorStatus } from "../../lib/api/api-errors"
import { formatExactCurrency } from "../../lib/formatters/decimal"
import { todayIso } from "../../lib/formatters/local-date"
import { useCompanyAccess } from "../../features/companies/company-access-context"
import { getOpenTitlesAging } from "../../features/reports/api/reports-api"
import { alertBadge, overdueAlerts } from "./header-alerts-model"

/**
 * Botão "Alertas" da barra (#672): títulos vencidos a pagar e a receber da
 * empresa selecionada, pelo aging do servidor. Outros tipos de alerta do
 * protótipo dependem de regra própria e ainda não entram.
 */
export function HeaderAlerts() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const allowed = hasPermission("FINANCIAL_ENTRY_VIEW") || hasPermission("FINANCIAL_ENTRY_MANAGE")
    const [open, setOpen] = useState(false)
    const asOf = todayIso()

    const [payables, receivables] = useQueries({
        queries: (["EXPENSE", "INCOME"] as const).map((direction) => ({
            queryKey: ["companies", companyId, "financial-reports", "aging", { direction, asOf, scope: "ALL" }],
            queryFn: () => getOpenTitlesAging(companyId!, direction, asOf, "ALL"),
            enabled: Boolean(companyId) && allowed,
            retry: false,
            staleTime: 60_000,
        })),
    })

    const failed = payables.isError || receivables.isError
    // Só com permissão e as duas consultas concluídas: nada de cache de outra sessão
    // nem total parcial quando uma direção falhou.
    const ready = Boolean(companyId) && allowed && payables.isSuccess && receivables.isSuccess
    const alerts = ready ? overdueAlerts(payables.data, receivables.data) : []
    const badge = alertBadge(alerts)
    const unavailable = [payables.error, receivables.error].some((error) => apiErrorStatus(error) === 404)

    return (
        <>
            <button
                type="button"
                className={open ? "icobtn on" : "icobtn"}
                title={badge ? `Alertas: ${badge}` : "Alertas"}
                aria-label={badge ? `Alertas (${badge})` : "Alertas"}
                onClick={() => setOpen(true)}
            >
                <svg
                    width="20"
                    height="20"
                    viewBox="0 0 20 20"
                    aria-hidden="true"
                >
                    <path
                        d="M10 2.5a5 5 0 00-5 5v3.2L3.6 13.5h12.8L15 10.7V7.5a5 5 0 00-5-5zM8 15.5a2 2 0 004 0"
                        fill="none"
                        stroke="currentColor"
                        strokeWidth="1.7"
                        strokeLinejoin="round"
                    />
                </svg>
                {badge ? <span className="cnt red">{badge}</span> : null}
            </button>

            {open ? (
                <Modal
                    width={520}
                    labelledBy="headerAlertsTitle"
                    onClose={() => setOpen(false)}
                >
                    <h2 id="headerAlertsTitle">Alertas</h2>
                    <p className="help">
                        Por enquanto, os alertas mostram os títulos vencidos até hoje
                        {selectedCompany ? ` em ${selectedCompany.name}` : ""}.
                    </p>

                    {!companyId ? (
                        <div className="empty">Selecione uma empresa.</div>
                    ) : !allowed ? (
                        <div className="empty">Seu acesso não inclui os lançamentos desta empresa.</div>
                    ) : payables.isPending || receivables.isPending ? (
                        <div className="empty">Carregando…</div>
                    ) : failed ? (
                        <div className="empty">
                            {unavailable
                                ? "Os títulos em aberto não estão disponíveis neste ambiente."
                                : "Não foi possível carregar os alertas."}
                        </div>
                    ) : alerts.length === 0 ? (
                        <div className="empty">Nenhum alerta no momento.</div>
                    ) : (
                        <div className="tblwrap">
                            <table>
                                <tbody>
                                    {alerts.map((alert) => (
                                        <tr key={alert.id}>
                                            <td>
                                                <span className="badge b-bad">{alert.count}</span> {alert.label}
                                            </td>
                                            <td className="n neg">{formatExactCurrency(alert.amount)}</td>
                                            <td>
                                                <Link
                                                    className="lnk"
                                                    to={alert.path}
                                                    onClick={() => setOpen(false)}
                                                >
                                                    Ver títulos
                                                </Link>
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>
                    )}

                    <div className="ma">
                        <button
                            type="button"
                            className="btn sec"
                            onClick={() => setOpen(false)}
                        >
                            Fechar
                        </button>
                    </div>
                </Modal>
            ) : null}
        </>
    )
}
