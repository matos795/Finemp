import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Modal } from "../../../components/finemp/modal"
import { Pager } from "../../../components/finemp/pager"
import { QueryError } from "../../../components/finemp/query-error"
import { useToast } from "../../../components/finemp/toast-context"
import { ApiError } from "../../../lib/api/api-client"
import { useCompanyPage } from "../../../lib/api/use-company-page"
import { formatExactCurrency, formatPreciseDecimal } from "../../../lib/formatters/decimal"
import { todayIso } from "../../../lib/formatters/local-date"
import { useCompanyAccess } from "../../companies/company-access-context"
import { InventoryAdjustmentDialog } from "../components/inventory-adjustment-dialog"
import { InventoryProductImportDialog } from "../components/inventory-product-import-dialog"
import { inventoryAdjustmentInvalidationKeys } from "../lib/inventory-adjustment-form"
import { buildInventoryInitialStock } from "../lib/inventory-initial-stock"
import {
    createInventoryProduct,
    deactivateInventoryProduct,
    listInventoryProducts,
    updateInventoryProduct,
} from "../api/inventory-products-api"
import type {
    InventoryProduct,
    InventoryProductValues,
} from "../types/inventory-product.types"

type DialogState = { product?: InventoryProduct } | null

function normalizeDecimal(value: string, scale: number) {
    const text = value.trim().replace(",", ".")

    return new RegExp(`^\\d+(?:\\.\\d{1,${scale}})?$`).test(text)
        ? text
        : null
}

export function InventoryProductsPage() {
    const { selectedCompany } = useCompanyAccess()

    return <InventoryProductsCompanyPage key={selectedCompany?.id ?? "no-company"} />
}

function InventoryProductsCompanyPage() {
    const { selectedCompany, hasPermission } = useCompanyAccess()
    const companyId = selectedCompany?.id
    const canManage = Boolean(companyId) && hasPermission("INVENTORY_MANAGE")
    const queryClient = useQueryClient()
    const showToast = useToast()

    const [searchText, setSearchText] = useState("")
    const [filters, setFilters] = useState<{ search: string; active: "" | "true" | "false" }>({
        search: "",
        active: "true",
    })
    const [dialog, setDialog] = useState<DialogState>(null)
    const [adjustment, setAdjustment] = useState<DialogState>(null)
    const [importOpen, setImportOpen] = useState(false)
    const [page, setPage] = useCompanyPage(companyId, JSON.stringify(filters))
    const [actionError, setActionError] = useState("")

    useEffect(() => {
        if (searchText === filters.search) return
        const timer = window.setTimeout(() => {
            setPage(0)
            setFilters((current) => ({ ...current, search: searchText }))
        }, 300)

        return () => window.clearTimeout(timer)
    }, [searchText, filters.search, setPage])

    const products = useQuery({
        queryKey: ["inventory-products", companyId, filters, page] as const,
        queryFn: ({ signal }) =>
            listInventoryProducts(companyId!, filters, page, signal),
        enabled: Boolean(companyId),
        placeholderData: (previous) => previous,
        retry: false,
    })

    useEffect(() => {
        const totalPages = products.data?.totalPages
        if (totalPages !== undefined && page > 0 && page >= totalPages) {
            setPage(Math.max(0, totalPages - 1))
        }
    }, [products.data?.totalPages, page, setPage])

    const deactivate = useMutation({
        mutationFn: (product: InventoryProduct) =>
            deactivateInventoryProduct(companyId!, product),
        onSuccess: async () => {
            setActionError("")
            await queryClient.invalidateQueries({
                queryKey: ["inventory-products", companyId],
            })
            showToast("Produto inativado.")
        },
        onError: async (error) => {
            if (error instanceof ApiError && error.status === 409) {
                await queryClient.invalidateQueries({
                    queryKey: ["inventory-products", companyId],
                })
                setActionError("O produto foi alterado por outro usuário. A lista foi atualizada.")
            } else if (error instanceof ApiError && error.status === 403) {
                setActionError("Seu acesso não permite inativar produtos.")
            } else {
                setActionError("Não foi possível inativar o produto.")
            }
        },
    })

    const items = products.data?.items ?? []

    return (
        <>
            <div className="filters">
                <div className="f">
                    <label htmlFor="inventoryProductStatus">Situação</label>
                    <select
                        id="inventoryProductStatus"
                        value={filters.active}
                        onChange={(event) => {
                            setPage(0)
                            setFilters({
                                ...filters,
                                active: event.target.value as "" | "true" | "false",
                            })
                        }}
                    >
                        <option value="">Todos</option>
                        <option value="true">Ativos</option>
                        <option value="false">Inativos</option>
                    </select>
                </div>

                <div className="f">
                    <label htmlFor="inventoryProductSearch">Buscar</label>
                    <input
                        id="inventoryProductSearch"
                        type="search"
                        maxLength={120}
                        placeholder="SKU, produto ou EAN…"
                        value={searchText}
                        onChange={(event) => setSearchText(event.target.value)}
                    />
                </div>

                {canManage ? (
                    <div className="f">
                        <label>&nbsp;</label>
                        <button type="button" className="btn" onClick={() => setDialog({})}>
                            + Produto
                        </button>
                    </div>
                ) : null}

                {canManage ? (
                    <div className="f">
                        <label>&nbsp;</label>
                        <button type="button" className="btn sec" onClick={() => setAdjustment({})}>
                            Ajuste / inventário
                        </button>
                    </div>
                ) : null}

                {canManage ? (
                    <div className="f">
                        <label>&nbsp;</label>
                        <button type="button" className="btn sec" onClick={() => setImportOpen(true)}>
                            Importar CSV
                        </button>
                    </div>
                ) : null}
            </div>

            {actionError ? <div className="warnbar">{actionError}</div> : null}

            {products.isError ? (
                <QueryError
                    error={products.error}
                    messages={{
                        400: "Confira os filtros informados.",
                        403: "Você não tem acesso ao estoque desta empresa.",
                    }}
                    fallback="Não foi possível carregar os produtos."
                    onRetry={() => products.refetch()}
                />
            ) : (
                <div className="panel" style={{ padding: 0 }}>
                    <div
                        className="tblwrap"
                        style={products.isPlaceholderData ? { opacity: 0.6 } : undefined}
                    >
                        <table>
                            <thead>
                                <tr>
                                    <th>SKU</th>
                                    <th>Produto</th>
                                    <th>Un.</th>
                                    <th className="n">Preço de venda</th>
                                    <th className="n">Estoque mínimo</th>
                                    <th className="n">Saldo</th>
                                    <th>Situação</th>
                                    {canManage ? <th>Ações</th> : null}
                                </tr>
                            </thead>
                            <tbody>
                                {items.map((product) => (
                                    <tr key={product.id}>
                                        <td className="mono">{product.sku || "—"}</td>
                                        <td>
                                            <b>{product.description}</b>
                                            <div className="sub">
                                                {[product.ncm && `NCM ${product.ncm}`, product.ean && `EAN ${product.ean}`]
                                                    .filter(Boolean)
                                                    .join(" · ") || "Sem NCM/EAN"}
                                            </div>
                                        </td>
                                        <td>{product.unit}</td>
                                        <td className="n">{formatExactCurrency(product.salePrice)}</td>
                                        <td className="n">{formatPreciseDecimal(product.minimumQuantity)}</td>
                                        <td className="n muted" title="Saldo será disponibilizado quando o Kardex estiver publicado.">
                                            —
                                            <div className="sub">Após o Kardex</div>
                                        </td>
                                        <td>
                                            <span className={product.active ? "badge b-ok" : "badge b-neu"}>
                                                {product.active ? "Ativo" : "Inativo"}
                                            </span>
                                        </td>
                                        {canManage ? (
                                            <td className="ctb-acts">
                                                <button
                                                    type="button"
                                                    className="btn sec sm"
                                                    onClick={() => setDialog({ product })}
                                                >
                                                    Editar
                                                </button>
                                                {product.active ? (
                                                    <button
                                                        type="button"
                                                        className="btn sec sm"
                                                        aria-label={`Ajustar estoque de ${product.description}`}
                                                        onClick={() => setAdjustment({ product })}
                                                    >
                                                        Ajustar
                                                    </button>
                                                ) : null}
                                                {product.active ? (
                                                    <button
                                                        type="button"
                                                        className="btn sec sm"
                                                        disabled={deactivate.isPending}
                                                        onClick={() => {
                                                            if (window.confirm(`Inativar ${product.description}? O histórico futuro será preservado.`)) {
                                                                setActionError("")
                                                                deactivate.mutate(product)
                                                            }
                                                        }}
                                                    >
                                                        Inativar
                                                    </button>
                                                ) : null}
                                            </td>
                                        ) : null}
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>

                    {products.isPending ? (
                        <div className="empty">Carregando…</div>
                    ) : items.length === 0 ? (
                        <div className="empty">Nenhum produto encontrado.</div>
                    ) : null}

                    <Pager
                        page={page}
                        totalPages={products.data?.totalPages ?? 0}
                        disabled={products.isFetching}
                        onChange={setPage}
                    />
                </div>
            )}

            {dialog && companyId ? (
                <InventoryProductDialog
                    key={dialog.product ? `${dialog.product.id}-${dialog.product.version}` : "new"}
                    companyId={companyId}
                    product={dialog.product}
                    onSaved={async () => {
                        await queryClient.invalidateQueries({
                            queryKey: ["inventory-products", companyId],
                        })
                        showToast(dialog.product ? "Produto atualizado." : "Produto cadastrado.")
                        setDialog(null)
                    }}
                    onClose={() => setDialog(null)}
                />
            ) : null}

            {adjustment && companyId && canManage ? (
                <InventoryAdjustmentDialog
                    key={adjustment.product?.id ?? "any-product"}
                    companyId={companyId}
                    product={adjustment.product}
                    onSaved={() => {
                        showToast("Ajuste registrado.")
                        setAdjustment(null)
                    }}
                    onClose={() => setAdjustment(null)}
                />
            ) : null}

            {importOpen && companyId && canManage ? (
                <InventoryProductImportDialog
                    key={companyId}
                    companyId={companyId}
                    onClose={() => setImportOpen(false)}
                />
            ) : null}
        </>
    )
}

function InventoryProductDialog({
    companyId,
    product,
    onSaved,
    onClose,
}: {
    companyId: string
    product?: InventoryProduct
    onSaved: () => Promise<void>
    onClose: () => void
}) {
    const queryClient = useQueryClient()
    const [sku, setSku] = useState(product?.sku ?? "")
    const [description, setDescription] = useState(product?.description ?? "")
    const [unit, setUnit] = useState(product?.unit ?? "UN")
    const [salePrice, setSalePrice] = useState(product?.salePrice ?? "0,00")
    const [minimumQuantity, setMinimumQuantity] = useState(product?.minimumQuantity ?? "0,000")
    const [ncm, setNcm] = useState(product?.ncm ?? "")
    const [ean, setEan] = useState(product?.ean ?? "")
    const [initialQuantity, setInitialQuantity] = useState("")
    const [initialUnitCost, setInitialUnitCost] = useState("")
    const [initialDate, setInitialDate] = useState(todayIso)
    const [error, setError] = useState("")

    const save = useMutation({
        mutationFn: async () => {
            setError("")
            const normalizedPrice = normalizeDecimal(salePrice, 2)
            const normalizedMinimum = normalizeDecimal(minimumQuantity, 3)

            if (
                description.trim().length < 2
                || description.trim().length > 150
                || unit.trim().length < 1
                || unit.trim().length > 10
                || normalizedPrice === null
                || normalizedMinimum === null
            ) {
                throw new Error("VALIDATION")
            }

            const values: InventoryProductValues = {
                sku: sku.trim() || null,
                description: description.trim(),
                unit: unit.trim(),
                salePrice: normalizedPrice,
                minimumQuantity: normalizedMinimum,
                ncm: ncm.trim() || null,
                ean: ean.trim() || null,
            }

            if (product) {
                return updateInventoryProduct(companyId, product, values)
            }

            const initialStock = buildInventoryInitialStock({
                quantity: initialQuantity,
                unitCost: initialUnitCost,
                date: initialDate,
            })
            if (!initialStock.ok) {
                throw new Error(`INITIAL_STOCK:${initialStock.message}`)
            }

            return createInventoryProduct(companyId, values, initialStock.value)
        },
        onSuccess: async () => {
            if (!product) {
                // O saldo inicial é um InventoryAdjustment: ajustes/Kardex da Company também mudam.
                await Promise.all(
                    inventoryAdjustmentInvalidationKeys(companyId).map((queryKey) =>
                        queryClient.invalidateQueries({ queryKey })),
                )
            }
            await onSaved()
        },
        onError: async (caught) => {
            if (caught instanceof Error && caught.message === "VALIDATION") {
                setError("Confira descrição, unidade, preço e estoque mínimo.")
                return
            }

            if (caught instanceof Error && caught.message.startsWith("INITIAL_STOCK:")) {
                setError(caught.message.slice("INITIAL_STOCK:".length))
                return
            }

            if (caught instanceof ApiError && caught.status === 400) {
                setError(!product && (initialQuantity.trim() || initialUnitCost.trim())
                    ? "Confira os dados do produto e do saldo inicial (quantidade e custo maiores que zero)."
                    : "Confira os dados do produto.")
                return
            }

            if (caught instanceof ApiError && caught.code === "INVENTORY_PRODUCT_DUPLICATE_SKU") {
                setError("Este SKU já está cadastrado nesta empresa.")
                return
            }

            if (caught instanceof ApiError && caught.status === 409) {
                await queryClient.invalidateQueries({
                    queryKey: ["inventory-products", companyId],
                })
                setError("O produto foi alterado por outro usuário. Feche e abra novamente.")
            } else if (caught instanceof ApiError && caught.status === 403) {
                setError("Seu acesso não permite alterar produtos.")
            } else {
                setError("Não foi possível salvar o produto.")
            }
        },
    })

    return (
        <Modal onClose={save.isPending ? undefined : onClose} labelledBy="inventoryProductDialogTitle">
            <h2 id="inventoryProductDialogTitle">{product ? "Editar produto" : "Novo produto"}</h2>

            <div className="fg">
                <div className="fl">
                    <label htmlFor="inventorySku">SKU</label>
                    <input id="inventorySku" maxLength={40} value={sku} onChange={(event) => setSku(event.target.value)} />
                </div>
                <div className="fl">
                    <label htmlFor="inventoryUnit">Unidade</label>
                    <input id="inventoryUnit" maxLength={10} value={unit} onChange={(event) => setUnit(event.target.value)} />
                </div>
                <div className="fl full">
                    <label htmlFor="inventoryDescription">Descrição</label>
                    <input id="inventoryDescription" maxLength={150} value={description} onChange={(event) => setDescription(event.target.value)} />
                </div>
                <div className="fl">
                    <label htmlFor="inventorySalePrice">Preço de venda</label>
                    <input id="inventorySalePrice" inputMode="decimal" value={salePrice} onChange={(event) => setSalePrice(event.target.value)} />
                </div>
                <div className="fl">
                    <label htmlFor="inventoryMinimum">Estoque mínimo</label>
                    <input id="inventoryMinimum" inputMode="decimal" value={minimumQuantity} onChange={(event) => setMinimumQuantity(event.target.value)} />
                </div>
                <div className="fl">
                    <label htmlFor="inventoryNcm">NCM</label>
                    <input id="inventoryNcm" maxLength={10} value={ncm} onChange={(event) => setNcm(event.target.value)} />
                </div>
                <div className="fl">
                    <label htmlFor="inventoryEan">EAN</label>
                    <input id="inventoryEan" maxLength={14} value={ean} onChange={(event) => setEan(event.target.value)} />
                </div>
            </div>

            {!product ? (
                <fieldset className="fg" style={{ border: "1px solid var(--bd)", borderRadius: 8, padding: 12, marginTop: 12 }}>
                    <legend>Saldo inicial (opcional)</legend>
                    <div className="fl">
                        <label htmlFor="inventoryInitialQuantity">Quantidade</label>
                        <input
                            id="inventoryInitialQuantity"
                            inputMode="decimal"
                            placeholder="0,000"
                            value={initialQuantity}
                            onChange={(event) => setInitialQuantity(event.target.value)}
                        />
                    </div>
                    <div className="fl">
                        <label htmlFor="inventoryInitialUnitCost">Custo unitário</label>
                        <input
                            id="inventoryInitialUnitCost"
                            inputMode="decimal"
                            placeholder="0,0000"
                            value={initialUnitCost}
                            onChange={(event) => setInitialUnitCost(event.target.value)}
                        />
                    </div>
                    <div className="fl">
                        <label htmlFor="inventoryInitialDate">Data</label>
                        <input
                            id="inventoryInitialDate"
                            type="date"
                            value={initialDate}
                            onChange={(event) => setInitialDate(event.target.value)}
                        />
                    </div>
                    <p className="help full">
                        Preenchido, cria a primeira movimentação de estoque (entrada com motivo “Saldo inicial”)
                        junto com o produto. Em branco, o produto nasce sem saldo. Depois do cadastro, o saldo
                        só muda por Ajuste / inventário.
                    </p>
                </fieldset>
            ) : null}

            {error ? <div className="warnbar">{error}</div> : null}

            <div className="actions">
                <button type="button" className="btn sec" disabled={save.isPending} onClick={onClose}>
                    Cancelar
                </button>
                <button type="button" className="btn" disabled={save.isPending} onClick={() => save.mutate()}>
                    {save.isPending ? "Salvando…" : "Salvar"}
                </button>
            </div>
        </Modal>
    )
}
