import { useState, type ReactNode } from "react"
import { useQuery } from "@tanstack/react-query"
import { Pager } from "../../../components/finemp/pager"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import { useAccountingContext } from "../accounting-context"
import { getTrialBalance } from "../api/accounting-data-api"
import { SourcePicker } from "../components/source-picker"
import { useSessionUserId } from "../hooks/use-accounting-area-queries"
import { effectiveSource, useAccountingSources } from "../hooks/use-accounting-sources"
import type { AccountingScreen } from "../lib/accounting-screens"
import { accountingV2Access, totalsPeriod } from "../lib/accounting-v2"
import { formatExactDecimal, isNegativeDecimal } from "../lib/exact-decimal"
import { accountingQueryKey } from "../lib/query-keys"
import { ScreenHeader } from "./accounting-screen-page"

const PAGE_SIZE = 100

function Money({ value }: { value: string }) {
    return <td className={isNegativeDecimal(value) ? "n neg" : "n"}>{formatExactDecimal(value)}</td>
}

interface TrialBalanceScreenProps {
    screen: AccountingScreen
    competence: string
    baseText: string
    onCompetenceChange: (competence: string) => void
}

/**
 * Balancete operacional (#552/#554): snapshot exato calculado pela consulta
 * oficial da origem. O frontend não deriva saldo, movimento nem sinal.
 */
export function TrialBalanceScreen(props: TrialBalanceScreenProps) {
    const { company, companyGrant } = useAccountingContext()
    const userId = useSessionUserId()
    const companyId = company?.companyId ?? null
    const permissions = companyGrant?.permissions ?? []
    const access = accountingV2Access(permissions)
    const sources = useAccountingSources(companyId, permissions)
    const [chosenSource, setChosenSource] = useState<string | null>(null)
    const sourceId = effectiveSource(sources.options, chosenSource)
    const [page, setPage] = useState(0)
    const period = totalsPeriod(props.competence, props.competence)

    const trialBalance = useQuery({
        queryKey: accountingQueryKey(
            userId,
            "trial-balance",
            companyId,
            sourceId,
            period.startDate,
            period.endDate,
            page,
        ),
        queryFn: () =>
            getTrialBalance(companyId as string, {
                accountingSourceId: sourceId as string,
                startDate: period.startDate,
                endDate: period.endDate,
                page,
                size: PAGE_SIZE,
            }),
        enabled: companyId !== null && sourceId !== null && access.ledger,
        placeholderData: (previous) => previous,
        retry: false,
    })

    let body: ReactNode

    if (!company) {
        body = <div className="empty">Escolha uma empresa no filtro do cabeçalho.</div>
    } else if (!access.ledger) {
        body = (
            <div className="empty">
                Sem acesso ao Balancete desta empresa. Escolher a empresa não libera os dados dela.
            </div>
        )
    } else if (sources.loading) {
        body = <div className="empty">Carregando…</div>
    } else if (sourceId === null) {
        body = (
            <div className="empty">
                Nenhuma fonte contábil desta empresa está visível para o seu acesso.
            </div>
        )
    } else if (trialBalance.isLoading) {
        body = <div className="empty">Carregando…</div>
    } else if (trialBalance.isError) {
        body = (
            <div className="empty">
                {apiErrorStatus(trialBalance.error) === 403
                    ? "Sem acesso ao Balancete desta empresa."
                    : "Não foi possível carregar o Balancete."}{" "}
                <button type="button" className="lnk" onClick={() => void trialBalance.refetch()}>
                    Tentar de novo
                </button>
            </div>
        )
    } else if (trialBalance.data?.availability === "NOT_PUBLISHED") {
        body = (
            <div className="empty">
                O Balancete desta competência ainda não foi publicado pela fonte contábil. Solicite uma
                sincronização exatamente para este mês; nenhum saldo é estimado pelo FINEMP.
            </div>
        )
    } else if (trialBalance.data) {
        const data = trialBalance.data

        body = (
            <>
                <div className="tbl-wrap">
                    <table>
                        <thead>
                            <tr>
                                <th>Classificação</th>
                                <th>Conta</th>
                                <th>Descrição</th>
                                <th className="r">Saldo anterior</th>
                                <th className="r">Débito</th>
                                <th className="r">Crédito</th>
                                <th className="r">Movimento</th>
                                <th className="r">Saldo atual</th>
                            </tr>
                        </thead>
                        <tbody>
                            {data.items.map((row) => (
                                <tr key={row.sourceAccountId}>
                                    <td className="mono">{row.classificationCode}</td>
                                    <td className="mono">{row.sourceAccountId}</td>
                                    <td>{row.description}</td>
                                    <Money value={row.openingBalance} />
                                    <Money value={row.debitTotal} />
                                    <Money value={row.creditTotal} />
                                    <Money value={row.movement} />
                                    <Money value={row.closingBalance} />
                                </tr>
                            ))}
                            {data.items.length === 0 && (
                                <tr>
                                    <td colSpan={8} className="empty">
                                        Balancete publicado sem contas para esta competência.
                                    </td>
                                </tr>
                            )}
                        </tbody>
                    </table>
                </div>
                <Pager
                    page={data.page}
                    totalPages={data.totalPages}
                    disabled={trialBalance.isFetching}
                    onChange={setPage}
                />
            </>
        )
    }

    return (
        <section id="p-ctbbal" className="grid" style={{ gap: 18 }} data-handoff="C2.9">
            <ScreenHeader {...props} />

            <div className="panel">
                <div className="toolbar">
                    <div className="l">
                        <h3 style={{ margin: 0 }}>Balancete da base contábil</h3>
                    </div>
                    <div className="rr">
                        <SourcePicker
                            options={sources.options}
                            value={sourceId}
                            onChange={(value) => {
                                setChosenSource(value)
                                setPage(0)
                            }}
                        />
                        <label>
                            Competência{" "}
                            <input
                                type="month"
                                className="search"
                                value={props.competence}
                                onChange={(event) => {
                                    if (event.target.value) {
                                        props.onCompetenceChange(event.target.value)
                                        setPage(0)
                                    }
                                }}
                            />
                        </label>
                    </div>
                </div>

                <p className="sub">
                    Saldo anterior, débitos, créditos, movimento e saldo atual como calculados pela consulta
                    operacional oficial da origem contábil. O FINEMP apenas apresenta o snapshot sincronizado.
                </p>

                {body}
            </div>
        </section>
    )
}
