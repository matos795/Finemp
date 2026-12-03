import { Fragment, useEffect, useMemo, useState, type ReactNode } from "react"
import { useQuery } from "@tanstack/react-query"
import { useSearchParams } from "react-router"
import { Pager } from "../../../components/finemp/pager"
import { apiErrorStatus } from "../../../lib/api/api-errors"
import { useAccountingContext } from "../accounting-context"
import { getDatasetCoverage, getOriginCatalog, searchMovements, type MovementItem } from "../api/accounting-data-api"
import { CoverageStatus } from "../components/coverage-status"
import { EntryCompositionModal } from "../components/entry-composition-modal"
import { MovementMetadataDetail } from "../components/movement-metadata-detail"
import { SourcePicker } from "../components/source-picker"
import { useSessionUserId } from "../hooks/use-accounting-area-queries"
import { effectiveSource, useAccountingSources } from "../hooks/use-accounting-sources"
import { useOriginCatalogs } from "../hooks/use-origin-catalogs"
import { accountFilterLabel, readLedgerParams } from "../lib/account-ledger"
import { readMovementMetadataFilters, writeMovementMetadataFilters } from "../lib/movement-metadata-filters"
import type { AccountingScreen } from "../lib/accounting-screens"
import { accountingV2Access, defaultMonthRange, formatDay, formatInstant, totalsPeriod } from "../lib/accounting-v2"
import { formatExactDecimal, isNegativeDecimal } from "../lib/exact-decimal"
import { accountingQueryKey } from "../lib/query-keys"
import { ScreenHeader } from "./accounting-screen-page"

const PAGE_SIZE = 50

function Amount({ value }: { value: string }) {
    return <td className={isNegativeDecimal(value) ? "n neg" : "n"}>{formatExactDecimal(value)}</td>
}

function currentMonth() {
    const today = new Date()

    return `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}`
}

interface MovementsScreenProps {
    screen: AccountingScreen
    competence: string
    baseText: string
    onCompetenceChange: (competence: string) => void
}

/**
 * Movimentos Contábeis (#475): /accounting-movements/search com os metadados
 * v2 (#509) num detalhe por lançamento e o catálogo técnico de origem como apoio.
 */
export function MovementsScreen(props: MovementsScreenProps) {
    const { company, companyGrant } = useAccountingContext()
    const userId = useSessionUserId()
    const companyId = company?.companyId ?? null
    const access = accountingV2Access(companyGrant?.permissions ?? [])
    const sources = useAccountingSources(companyId, companyGrant?.permissions ?? [])
    // Razão por conta (#583): conta e fonte vêm da URL para abrir a partir de outras telas.
    const [searchParams, setSearchParams] = useSearchParams()
    const ledger = readLedgerParams(searchParams)
    const metadataFilters = readMovementMetadataFilters(searchParams)
    // Só vale filtro de conta de uma fonte desta empresa (URL antiga de outra empresa não filtra).
    const sourceKnown = ledger.sourceId !== null && sources.options.some((option) => option.id === ledger.sourceId)
    const accountId = sourceKnown ? ledger.accountId : null
    // Filtro na URL ainda não confirmado (fontes carregando ou com falha): não consulta sem a conta.
    const ledgerPending = ledger.accountId !== null && !sourceKnown
    const [accountLabel, setAccountLabel] = useState<{ accountId: string; label: string | null } | null>(null)
    const [chosenSource, setChosenSource] = useState<string | null>(null)
    // A fonte da URL (razão da conta) prevalece: Voltar/Avançar do navegador restauram conta e fonte juntas.
    const sourceId = effectiveSource(sources.options, ledger.sourceId ?? chosenSource)
    const activeSource = sources.items.find((source) => source.id === sourceId) ?? null
    const [chosenRange, setRange] = useState<{ from: string; to: string } | null>(null)
    // A página pertence ao filtro: outra conta/fonte (inclusive por Voltar/Avançar) começa na página 1.
    const filterKey = [
        accountId ?? "-",
        sourceId ?? "-",
        metadataFilters.batchCode,
        metadataFilters.documentNumber,
        metadataFilters.originCode,
    ].join("|")
    const [pageState, setPageState] = useState({ key: filterKey, page: 0 })
    const page = pageState.key === filterKey ? pageState.page : 0
    const setPage = (next: number) => setPageState({ key: filterKey, page: next })

    // Conta/fonte que não pertencem às fontes desta empresa saem da URL.
    useEffect(() => {
        if (!sources.loaded || sourceKnown || (ledger.accountId === null && ledger.sourceId === null)) return
        const next = new URLSearchParams(searchParams)
        next.delete("conta")
        next.delete("fonte")
        setSearchParams(next, { replace: true })
    }, [sources.loaded, sourceKnown, ledger.accountId, ledger.sourceId, searchParams, setSearchParams])
    const [open, setOpen] = useState<string | null>(null)
    const [composition, setComposition] = useState<MovementItem | null>(null)
    // Mesma chave do CoverageStatus: uma só consulta para a faixa e o período inicial.
    const coverage = useQuery({
        queryKey: accountingQueryKey(userId, "coverage", companyId, sourceId, "MOVEMENTS", ""),
        queryFn: () => getDatasetCoverage(companyId as string, { accountingSourceId: sourceId as string, dataset: "MOVEMENTS" }),
        enabled: companyId !== null && sourceId !== null && access.ledger,
        retry: false,
    })
    const range = chosenRange ?? defaultMonthRange(coverage.data, currentMonth())
    const period = totalsPeriod(range.from, range.to)

    const movements = useQuery({
        queryKey: accountingQueryKey(
            userId,
            "movements",
            companyId,
            "v2",
            sourceId,
            accountId,
            metadataFilters.batchCode,
            metadataFilters.documentNumber,
            metadataFilters.originCode,
            period.startDate,
            period.endDate,
            page,
        ),
        queryFn: () =>
            searchMovements(companyId as string, {
                accountId: accountId ?? undefined,
                accountingSourceId: sourceId ?? undefined,
                batchCode: metadataFilters.batchCode,
                documentNumber: metadataFilters.documentNumber,
                originCode: metadataFilters.originCode,
                startDate: period.startDate,
                endDate: period.endDate,
                page,
                size: PAGE_SIZE,
            }),
        enabled:
            companyId !== null && access.ledger && period.valid && !sources.loading && !coverage.isLoading && !ledgerPending,
        // Só mantém a página anterior quando fonte, conta e metadados são os mesmos.
        // Outro filtro nunca exibe linhas/totais anteriores como se fossem dele.
        placeholderData: (previous, previousQuery) =>
            previousQuery?.queryKey[5] === sourceId && previousQuery?.queryKey[6] === accountId &&
            previousQuery?.queryKey[7] === metadataFilters.batchCode &&
            previousQuery?.queryKey[8] === metadataFilters.documentNumber &&
            previousQuery?.queryKey[9] === metadataFilters.originCode
                ? previous
                : undefined,
        retry: false,
    })

    const catalog = useQuery({
        queryKey: accountingQueryKey(userId, "origin-catalog", companyId, sourceId),
        queryFn: () => getOriginCatalog(companyId as string, sourceId as string),
        enabled: companyId !== null && sourceId !== null && access.ledger,
        retry: false,
    })

    // Catálogo por fonte de cada lançamento exibido: o código cru vem sempre primeiro.
    const pageSources = useMemo(
        () => (movements.data?.items ?? []).map((item) => item.accountingSourceId),
        [movements.data],
    )
    const catalogs = useOriginCatalogs(companyId, pageSources, access.ledger)

    function filterAccount(item: MovementItem | null) {
        const next = new URLSearchParams(searchParams)

        if (item) {
            next.set("conta", item.accountId)
            next.set("fonte", item.accountingSourceId)
            setAccountLabel({ accountId: item.accountId, label: accountFilterLabel([item], item.accountId) })
        } else {
            next.delete("conta")
            next.delete("fonte")
            setAccountLabel(null)
            // Ao remover o filtro, continua na mesma fonte da conta.
            if (ledger.sourceId) setChosenSource(ledger.sourceId)
        }

        setSearchParams(next)
        setPage(0)
        setOpen(null)
    }

    function changeMetadataFilters(nextFilters: typeof metadataFilters) {
        setSearchParams(writeMovementMetadataFilters(searchParams, nextFilters))
        setPage(0)
        setOpen(null)
    }

    const filterLabel =
        accountId === null
            ? null
            : ((accountLabel?.accountId === accountId ? accountLabel.label : null) ??
              accountFilterLabel(movements.data?.items ?? [], accountId))

    function changeRange(next: { from: string; to: string }) {
        setRange(next)
        setPage(0)
        setOpen(null)
    }

    let body: ReactNode

    if (!company) {
        body = <div className="empty">Escolha uma empresa no filtro do cabeçalho.</div>
    } else if (!access.ledger) {
        body = (
            <div className="empty">
                Sem acesso aos lançamentos contábeis desta empresa. Escolher a empresa não libera os dados dela.
            </div>
        )
    } else if (!period.valid) {
        body = <div className="empty">O início deve ser anterior ao fim.</div>
    } else if (ledgerPending && sources.failed) {
        body = (
            <div className="empty">
                Não foi possível confirmar a fonte contábil da conta.{" "}
                <button type="button" className="lnk" onClick={() => sources.retry()}>
                    Tentar de novo
                </button>
            </div>
        )
    } else if (movements.isLoading || sources.loading || coverage.isLoading || ledgerPending) {
        body = <div className="empty">Carregando…</div>
    } else if (movements.isError) {
        body = (
            <div className="empty">
                {apiErrorStatus(movements.error) === 403
                    ? "Sem acesso aos lançamentos contábeis desta empresa."
                    : "Não foi possível carregar os lançamentos."}{" "}
                <button type="button" className="lnk" onClick={() => void movements.refetch()}>
                    Tentar de novo
                </button>
            </div>
        )
    } else if (movements.data) {
        const data = movements.data

        body = (
            <>
                <div className="tbl-wrap">
                    <table>
                        <thead>
                            <tr>
                                <th>Data</th>
                                <th>Conta</th>
                                <th>Lançamento</th>
                                <th>Histórico</th>
                                <th className="r">Débito</th>
                                <th className="r">Crédito</th>
                                <th />
                            </tr>
                        </thead>
                        <tbody>
                            {data.items.map((item) => (
                                <Fragment key={item.id}>
                                    <tr className={open === item.id ? "dp-on" : undefined}>
                                        <td className="mono">{formatDay(item.accountingDate)}</td>
                                        <td className="wrapcell">
                                            {item.accountDescription ?? ""}
                                            <small className="dp-cod">{item.accountKey}</small>
                                        </td>
                                        <td className="mono">{item.sourceEntryKey}</td>
                                        <td className="wrapcell">{item.history ?? ""}</td>
                                        {item.side === "DEBIT" ? <Amount value={item.amount} /> : <td className="n" />}
                                        {item.side === "CREDIT" ? <Amount value={item.amount} /> : <td className="n" />}
                                        <td className="ctb-acts">
                                            <button
                                                type="button"
                                                className="btn sq"
                                                aria-expanded={open === item.id}
                                                onClick={() => setOpen(open === item.id ? null : item.id)}
                                            >
                                                {open === item.id ? "Ocultar" : "Detalhes"}
                                            </button>
                                            {accountId !== item.accountId && (
                                                <button
                                                    type="button"
                                                    className="btn sq"
                                                    title="Lançamentos desta conta no período, com os totais da conta"
                                                    onClick={() => filterAccount(item)}
                                                >
                                                    Razão da conta
                                                </button>
                                            )}
                                            <button
                                                type="button"
                                                className="btn sq"
                                                title="Todas as linhas e a origem técnica deste lançamento"
                                                onClick={() => setComposition(item)}
                                            >
                                                Composição
                                            </button>
                                        </td>
                                    </tr>
                                    {open === item.id && (
                                        <tr className="dp-ed">
                                            <td colSpan={7}>
                                                <MovementMetadataDetail
                                                    item={item}
                                                    originDescriptions={catalogs.get(item.accountingSourceId)}
                                                    onFilter={(field, value) =>
                                                        changeMetadataFilters({
                                                            ...metadataFilters,
                                                            [field]: value,
                                                        })
                                                    }
                                                />
                                            </td>
                                        </tr>
                                    )}
                                </Fragment>
                            ))}
                            {data.items.length === 0 && (
                                <tr>
                                    <td colSpan={7} className="empty">
                                        {accountId
                                            ? "Sem lançamentos importados lançados diretamente nesta conta no período."
                                            : "Sem lançamentos importados no período."}
                                    </td>
                                </tr>
                            )}
                        </tbody>
                        {data.totalItems > 0 && (
                            <tfoot>
                                <tr className="tot">
                                    <td colSpan={4}>
                                        {accountId ? "Totais da conta no período" : "Totais do período"} (
                                        {data.totalItems} lançamentos)
                                    </td>
                                    <Amount value={data.totals.debit} />
                                    <Amount value={data.totals.credit} />
                                    <td />
                                </tr>
                            </tfoot>
                        )}
                    </table>
                </div>
                <Pager page={data.page} totalPages={data.totalPages} disabled={movements.isFetching} onChange={setPage} />
            </>
        )
    }

    return (
        <section id="p-ctbmov" className="grid" style={{ gap: 18 }} data-handoff="C2.9">
            <ScreenHeader {...props} />

            <div className="panel">
                <div className="toolbar">
                    <div className="l">
                        <h3 style={{ margin: 0 }}>{accountId ? "Razão da conta" : "Lançamentos do período"}</h3>
                    </div>
                    <div className="rr">
                        <SourcePicker
                            options={sources.options}
                            value={sourceId}
                            onChange={(value) => {
                                // A conta pertence a uma fonte: trocar de fonte remove o filtro da URL.
                                if (accountId || ledger.sourceId) filterAccount(null)
                                setChosenSource(value)
                                setPage(0)
                            }}
                        />
                        <label>
                            De{" "}
                            <input
                                type="month"
                                className="search"
                                value={range.from}
                                onChange={(event) => event.target.value && changeRange({ ...range, from: event.target.value })}
                            />
                        </label>
                        <label>
                            Até{" "}
                            <input
                                type="month"
                                className="search"
                                value={range.to}
                                onChange={(event) => event.target.value && changeRange({ ...range, to: event.target.value })}
                            />
                        </label>
                    </div>
                </div>

                <div className="filters" aria-label="Filtros de metadados do lançamento">
                    <div className="f">
                        <label htmlFor="movement-batch">Lote</label>
                        <input
                            key={`batch-${metadataFilters.batchCode}`}
                            id="movement-batch"
                            type="text"
                            maxLength={255}
                            defaultValue={metadataFilters.batchCode}
                            onBlur={(event) =>
                                changeMetadataFilters({ ...metadataFilters, batchCode: event.currentTarget.value })
                            }
                            onKeyDown={(event) => {
                                if (event.key === "Enter") event.currentTarget.blur()
                            }}
                            placeholder="Código exato"
                        />
                    </div>
                    <div className="f">
                        <label htmlFor="movement-document">Documento</label>
                        <input
                            key={`document-${metadataFilters.documentNumber}`}
                            id="movement-document"
                            type="text"
                            maxLength={255}
                            defaultValue={metadataFilters.documentNumber}
                            onBlur={(event) =>
                                changeMetadataFilters({ ...metadataFilters, documentNumber: event.currentTarget.value })
                            }
                            onKeyDown={(event) => {
                                if (event.key === "Enter") event.currentTarget.blur()
                            }}
                            placeholder="Número exato"
                        />
                    </div>
                    <div className="f">
                        <label htmlFor="movement-origin">Origem</label>
                        {catalog.data?.availability === "AVAILABLE" ? (
                            <select
                                id="movement-origin"
                                value={metadataFilters.originCode}
                                onChange={(event) =>
                                    changeMetadataFilters({ ...metadataFilters, originCode: event.target.value })
                                }
                            >
                                <option value="">Todas</option>
                                {metadataFilters.originCode &&
                                !catalog.data.items.some((entry) => entry.originCode === metadataFilters.originCode) ? (
                                    <option value={metadataFilters.originCode}>{metadataFilters.originCode}</option>
                                ) : null}
                                {catalog.data.items.map((entry) => (
                                    <option key={entry.originCode} value={entry.originCode}>
                                        {entry.originCode} · {entry.description}
                                    </option>
                                ))}
                            </select>
                        ) : (
                            <input
                                key={`origin-${metadataFilters.originCode}`}
                                id="movement-origin"
                                type="text"
                                maxLength={255}
                                defaultValue={metadataFilters.originCode}
                                onBlur={(event) =>
                                    changeMetadataFilters({ ...metadataFilters, originCode: event.currentTarget.value })
                                }
                                onKeyDown={(event) => {
                                    if (event.key === "Enter") event.currentTarget.blur()
                                }}
                                placeholder="Código exato"
                            />
                        )}
                    </div>
                </div>

                {(metadataFilters.batchCode || metadataFilters.documentNumber || metadataFilters.originCode) &&
                activeSource?.type === "FILE_IMPORT" ? (
                    <div className="alert i">
                        Filtros por lote, documento e origem só encontram lançamentos com metadados sincronizados pelo Connector.
                    </div>
                ) : null}

                {company && access.ledger && sourceId !== null && (
                    <CoverageStatus companyId={company.companyId} accountingSourceId={sourceId} dataset="MOVEMENTS" />
                )}

                {company && access.ledger && accountId && (
                    <div className="sub" role="status">
                        Conta: <b>{filterLabel ?? "conta selecionada"}</b> ·{" "}
                        <button type="button" className="lnk" onClick={() => filterAccount(null)}>
                            Remover filtro
                        </button>
                    </div>
                )}

                {body}
            </div>

            {company && access.ledger && sourceId !== null && (
                <details className="panel">
                    <summary>
                        <h3 style={{ display: "inline", margin: 0 }}>Catálogo técnico de origem</h3>
                    </summary>
                    {catalog.isLoading ? (
                        <div className="empty">Carregando…</div>
                    ) : catalog.isError ? (
                        <div className="empty">
                            {apiErrorStatus(catalog.error) === 403
                                ? "Sem acesso ao catálogo de origem desta empresa."
                                : "Não foi possível carregar o catálogo de origem."}
                        </div>
                    ) : catalog.data?.availability !== "AVAILABLE" ? (
                        <div className="empty">O catálogo técnico de origem ainda não foi publicado para esta fonte.</div>
                    ) : (
                        <>
                            <p className="sub">
                                Códigos e descrições técnicas da origem contábil, publicados em{" "}
                                {formatInstant(catalog.data.publishedAt ?? "")}. Exibidos sem interpretação.
                            </p>
                            <div className="tbl-wrap">
                                <table>
                                    <thead>
                                        <tr>
                                            <th>Código</th>
                                            <th>Descrição técnica</th>
                                        </tr>
                                    </thead>
                                    <tbody>
                                        {catalog.data.items.map((entry) => (
                                            <tr key={entry.originCode}>
                                                <td className="mono">{entry.originCode}</td>
                                                <td className="wrapcell">{entry.description}</td>
                                            </tr>
                                        ))}
                                        {catalog.data.items.length === 0 && (
                                            <tr>
                                                <td colSpan={2} className="empty">
                                                    O catálogo publicado está vazio.
                                                </td>
                                            </tr>
                                        )}
                                    </tbody>
                                </table>
                            </div>
                        </>
                    )}
                </details>
            )}

            {composition && company && (
                <EntryCompositionModal
                    companyId={company.companyId}
                    movement={composition}
                    onClose={() => setComposition(null)}
                />
            )}
        </section>
    )
}
