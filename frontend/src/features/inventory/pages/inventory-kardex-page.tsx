import { useEffect, useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Pager } from "../../../components/finemp/pager"
import { QueryError } from "../../../components/finemp/query-error"
import { useToast } from "../../../components/finemp/toast-context"
import { useCompanyPage } from "../../../lib/api/use-company-page"
import { formatIsoDate } from "../../../lib/formatters/decimal"
import { useCompanyAccess } from "../../companies/company-access-context"
import { listInventoryKardex } from "../api/inventory-kardex-api"
import { listInventoryProducts } from "../api/inventory-products-api"
import { InventoryAdjustmentDialog } from "../components/inventory-adjustment-dialog"
import {
    KARDEX_COVERAGE_NOTICE,
    formatKardexCost,
    formatKardexQuantity,
    inventoryKardexQueryKey,
    kardexAdjustmentTypeLabel,
    kardexPlaceholder,
} from "../lib/inventory-kardex"
import type { InventoryKardexFilters } from "../types/inventory-kardex.types"

const emptyFilters: InventoryKardexFilters = { productId: "", from: "", to: "", origin: "" }

export function InventoryKardexPage() {
    const { selectedCompany } = useCompanyAccess()

    return <InventoryKardexCompanyPage key={selectedCompany?.id ?? "no-company"} />
}

/**
 * Movimentações (kardex) — leitura parcial do backend (#751). Saldo, custo
 * aplicado, custo médio e resumo chegam calculados; aqui só há apresentação.
 */
function InventoryKardexCompanyPage() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const canManage = Boolean(companyId) && hasPermission("INVENTORY_MANAGE")
    const showToast = useToast()

    const [filters, setFilters] = useState<InventoryKardexFilters>(emptyFilters)
    const [productSearchText, setProductSearchText] = useState("")
    const [productSearch, setProductSearch] = useState("")
    const [adjustmentOpen, setAdjustmentOpen] = useState(false)
    const [page, setPage] = useCompanyPage(companyId, JSON.stringify(filters))

    useEffect(() => {
        const timer = window.setTimeout(() => setProductSearch(productSearchText.trim()), 300)
        return () => window.clearTimeout(timer)
    }, [productSearchText])

    const products = useQuery({
        queryKey: ["inventory-products", companyId, { search: productSearch, active: "" }, 0, "kardex-filter"] as const,
        queryFn: ({ signal }) =>
            listInventoryProducts(companyId!, { search: productSearch, active: "" }, 0, signal),
        enabled: Boolean(companyId),
        retry: false,
    })

    const kardex = useQuery({
        queryKey: inventoryKardexQueryKey(companyId ?? "", filters, page),
        queryFn: ({ signal }) => listInventoryKardex(companyId!, filters, page, signal),
        enabled: Boolean(companyId),
        placeholderData: (previous, previousQuery) => kardexPlaceholder(filters, previous, previousQuery),
        retry: false,
    })

    useEffect(() => {
        const totalPages = kardex.data?.totalPages
        if (totalPages !== undefined && page > 0 && page >= totalPages) {
            setPage(Math.max(0, totalPages - 1))
        }
    }, [kardex.data?.totalPages, page, setPage])

    function change(next: Partial<InventoryKardexFilters>) {
        setPage(0)
        setFilters((current) => ({ ...current, ...next }))
    }

    const productOptions = products.data?.items ?? []
    const selectedProduct = productOptions.find((item) => item.id === filters.productId)
    const data = kardex.data
    const summary = data?.summary ?? null
    const items = data?.items ?? []
    const showProductColumn = !filters.productId

    return (
        <>
            <div className="filters">
                <div className="f">
                    <label htmlFor="kardexProductSearch">Buscar produto</label>
                    <input
                        id="kardexProductSearch"
                        type="search"
                        maxLength={120}
                        placeholder="SKU, produto ou EAN…"
                        value={productSearchText}
                        onChange={(event) => setProductSearchText(event.target.value)}
                    />
                </div>
                <div className="f">
                    <label htmlFor="kardexProduct">Produto</label>
                    <select
                        id="kardexProduct"
                        style={{ maxWidth: 300 }}
                        value={filters.productId}
                        onChange={(event) => change({ productId: event.target.value })}
                    >
                        <option value="">Todos</option>
                        {filters.productId && !selectedProduct ? (
                            <option value={filters.productId}>Produto selecionado</option>
                        ) : null}
                        {productOptions.map((product) => (
                            <option key={product.id} value={product.id}>
                                {product.sku ? `${product.sku} · ${product.description}` : product.description}
                                {product.active ? "" : " (inativo)"}
                            </option>
                        ))}
                    </select>
                </div>
                <div className="f">
                    <label htmlFor="kardexOrigin">Origem</label>
                    <select
                        id="kardexOrigin"
                        value={filters.origin}
                        onChange={(event) =>
                            change({ origin: event.target.value as InventoryKardexFilters["origin"] })}
                    >
                        <option value="">Todas</option>
                        <option value="MANUAL_ADJUSTMENT">Ajustes</option>
                    </select>
                </div>
                <div className="f">
                    <label htmlFor="kardexFrom">De</label>
                    <input
                        id="kardexFrom"
                        type="date"
                        value={filters.from}
                        onChange={(event) => change({ from: event.target.value })}
                    />
                </div>
                <div className="f">
                    <label htmlFor="kardexTo">Até</label>
                    <input
                        id="kardexTo"
                        type="date"
                        value={filters.to}
                        onChange={(event) => change({ to: event.target.value })}
                    />
                </div>
                {canManage ? (
                    <div className="f">
                        <label>&nbsp;</label>
                        <button type="button" className="btn sec" onClick={() => setAdjustmentOpen(true)}>
                            Ajuste / inventário
                        </button>
                    </div>
                ) : null}
            </div>

            <div className="warnbar" role="note">{KARDEX_COVERAGE_NOTICE}</div>

            {kardex.isError ? (
                <QueryError
                    error={kardex.error}
                    messages={{
                        400: "Confira os filtros: a data inicial não pode ser posterior à final.",
                        403: "Você não tem acesso ao estoque desta empresa.",
                        404: "O produto selecionado não foi encontrado nesta empresa.",
                    }}
                    fallback="Não foi possível carregar as movimentações."
                    onRetry={() => kardex.refetch()}
                />
            ) : (
                <>
                    {summary ? (
                        <div className="cards">
                            <div className="card">
                                <div className="lb">Saldo atual</div>
                                <div className="vl">
                                    {formatKardexQuantity(summary.currentBalance)} {selectedProduct?.unit ?? items[0]?.unit ?? ""}
                                </div>
                                <div className="sub">{selectedProduct?.description ?? items[0]?.description ?? ""}</div>
                            </div>
                            <div className="card">
                                <div className="lb">Custo médio</div>
                                <div className="vl">{formatKardexCost(summary.currentAverageCost)}</div>
                                <div className="sub">todo o histórico de ajustes</div>
                            </div>
                            <div className="card">
                                <div className="lb">Entradas no filtro</div>
                                <div className="vl">{formatKardexQuantity(summary.filteredInboundQuantity)}</div>
                                <div className="sub">{summary.filteredInboundMovements} movimento(s)</div>
                            </div>
                            <div className="card">
                                <div className="lb">Saídas no filtro</div>
                                <div className="vl">{formatKardexQuantity(summary.filteredOutboundQuantity)}</div>
                                <div className="sub">{summary.filteredOutboundMovements} movimento(s)</div>
                            </div>
                        </div>
                    ) : null}

                    <div className="panel" style={{ padding: 0 }}>
                        <div className="tblwrap" style={kardex.isPlaceholderData ? { opacity: 0.6 } : undefined}>
                            <table>
                                <thead>
                                    <tr>
                                        <th>Data</th>
                                        {showProductColumn ? <th>Produto</th> : null}
                                        <th>Origem</th>
                                        <th>Histórico</th>
                                        <th className="n">Entrada</th>
                                        <th className="n">Saída</th>
                                        <th className="n">Saldo</th>
                                        <th className="n">Custo unit.</th>
                                        <th className="n">Custo médio</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {items.map((row) => (
                                        <tr key={row.movementId}>
                                            <td>{formatIsoDate(row.date)}</td>
                                            {showProductColumn ? (
                                                <td>
                                                    <b>{row.description}</b>
                                                    <div className="sub">{[row.sku, row.unit].filter(Boolean).join(" · ")}</div>
                                                </td>
                                            ) : null}
                                            <td>
                                                <span className="badge b-neu">Ajuste · {kardexAdjustmentTypeLabel(row.adjustmentType)}</span>
                                            </td>
                                            <td>
                                                {row.reason}
                                                {row.note ? <div className="sub">{row.note}</div> : null}
                                            </td>
                                            <td className="n">{formatKardexQuantity(row.quantityIn)}</td>
                                            <td className="n">{formatKardexQuantity(row.quantityOut)}</td>
                                            <td className="n">{formatKardexQuantity(row.balanceAfter)}</td>
                                            <td className="n">{formatKardexCost(row.unitCostApplied)}</td>
                                            <td className="n">{formatKardexCost(row.averageCostAfter)}</td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>

                        {kardex.isPending ? (
                            <div className="empty">Carregando…</div>
                        ) : items.length === 0 ? (
                            <div className="empty">Nenhuma movimentação com esses filtros.</div>
                        ) : null}

                        <Pager
                            page={page}
                            totalPages={data?.totalPages ?? 0}
                            disabled={kardex.isFetching}
                            onChange={setPage}
                        />
                    </div>

                    {data?.partial ? (
                        <p className="help">
                            Saldo e custo médio de cada linha consideram todo o histórico de ajustes do produto,
                            independentemente do período filtrado. No mesmo dia, entradas são valoradas antes das saídas;
                            a linha de cima mostra o estado mais recente. Custos exibidos com até 4 casas.
                        </p>
                    ) : null}
                </>
            )}

            {adjustmentOpen && companyId && canManage ? (
                <InventoryAdjustmentDialog
                    key={filters.productId || "any-product"}
                    companyId={companyId}
                    product={selectedProduct?.active ? selectedProduct : undefined}
                    onSaved={() => {
                        showToast("Ajuste registrado.")
                        setAdjustmentOpen(false)
                    }}
                    onClose={() => setAdjustmentOpen(false)}
                />
            ) : null}
        </>
    )
}
