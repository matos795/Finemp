import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Modal } from "../../../components/finemp/modal"
import { todayIso } from "../../../lib/formatters/local-date"
import { createInventoryAdjustment } from "../api/inventory-adjustments-api"
import { listInventoryProducts } from "../api/inventory-products-api"
import { formatPreciseDecimal } from "../../../lib/formatters/decimal"
import {
    INVENTORY_ADJUSTMENT_REASON_SUGGESTIONS,
    buildInventoryAdjustmentRequest,
    inventoryAdjustmentErrorMessage,
    inventoryAdjustmentInvalidationKeys,
    parseInventoryDecimalInput,
} from "../lib/inventory-adjustment-form"
import type {
    InventoryAdjustmentRequest,
    InventoryAdjustmentType,
} from "../types/inventory-adjustment.types"
import type { InventoryProduct } from "../types/inventory-product.types"

const typeLabels: Record<InventoryAdjustmentType, string> = {
    COUNT: "Inventário (contagem)",
    INBOUND: "Entrada",
    OUTBOUND: "Saída",
}

function productLabel(product: InventoryProduct) {
    return product.sku ? `${product.sku} — ${product.description}` : product.description
}

/**
 * Registro de InventoryAdjustment (#741/#753), reutilizável por Produtos e,
 * depois, pelo Kardex. O React só monta o pedido: delta do inventário, custo
 * médio e validação do histórico são decididos pelo backend.
 */
export function InventoryAdjustmentDialog({
    companyId,
    product,
    onSaved,
    onClose,
}: {
    companyId: string
    /** Produto da linha; abre pré-selecionado. */
    product?: InventoryProduct
    onSaved: () => void
    onClose: () => void
}) {
    const queryClient = useQueryClient()
    const [picked, setPicked] = useState<InventoryProduct | undefined>(product)
    const productId = picked?.id ?? ""
    const [productSearchText, setProductSearchText] = useState("")
    const [productSearch, setProductSearch] = useState("")
    const [type, setType] = useState<InventoryAdjustmentType>("COUNT")
    const [adjustmentDate, setAdjustmentDate] = useState(todayIso)
    const [quantity, setQuantity] = useState("")
    const [unitCost, setUnitCost] = useState("")
    const [reason, setReason] = useState("Inventário")
    const [note, setNote] = useState("")
    const [error, setError] = useState("")

    useEffect(() => {
        const timer = window.setTimeout(() => setProductSearch(productSearchText.trim()), 300)
        return () => window.clearTimeout(timer)
    }, [productSearchText])

    // Só produtos ativos: o backend rejeita novo ajuste em produto inativo.
    const activeProducts = useQuery({
        queryKey: ["inventory-products", companyId, { search: productSearch, active: "true" }, 0, "adjustment-picker"] as const,
        queryFn: ({ signal }) =>
            listInventoryProducts(companyId, { search: productSearch, active: "true" }, 0, signal),
        enabled: !product,
        retry: false,
    })

    const found = activeProducts.data?.items ?? []
    // O produto já escolhido continua visível mesmo que a busca mude.
    const options = picked && !found.some((item) => item.id === picked.id)
        ? [picked, ...found]
        : found

    const save = useMutation({
        mutationFn: (request: InventoryAdjustmentRequest) =>
            createInventoryAdjustment(companyId, request),
        onSuccess: async () => {
            await Promise.all(
                inventoryAdjustmentInvalidationKeys(companyId).map((queryKey) =>
                    queryClient.invalidateQueries({ queryKey })),
            )
        },
        onError: (caught) => setError(inventoryAdjustmentErrorMessage(caught)),
    })

    function submit() {
        const built = buildInventoryAdjustmentRequest({
            productId,
            type,
            adjustmentDate,
            quantity,
            unitCost,
            reason,
            note,
        })
        if (!built.ok) {
            setError(built.message)
            return
        }
        setError("")
        // Callback no mutate: não dispara se o modal já foi desmontado (ex.: troca de Company).
        save.mutate(built.request, { onSuccess: () => onSaved() })
    }

    function changeType(next: InventoryAdjustmentType) {
        setType(next)
        setError("")
        if (next !== "INBOUND") setUnitCost("")
        if (reason === "Inventário" && next !== "COUNT") setReason("")
        if (!reason.trim() && next === "COUNT") setReason("Inventário")
    }

    return (
        <Modal
            width={640}
            onClose={save.isPending ? undefined : onClose}
            labelledBy="inventoryAdjustmentDialogTitle"
        >
            <h2 id="inventoryAdjustmentDialogTitle">Ajuste / inventário</h2>

            <div className="fg">
                {product ? (
                    <div className="fl full">
                        <label htmlFor="inventoryAdjustmentProduct">Produto</label>
                        <input id="inventoryAdjustmentProduct" readOnly value={productLabel(product)} />
                    </div>
                ) : (
                    <>
                        <div className="fl">
                            <label htmlFor="inventoryAdjustmentProductSearch">Buscar produto</label>
                            <input
                                id="inventoryAdjustmentProductSearch"
                                type="search"
                                maxLength={120}
                                placeholder="SKU, produto ou EAN…"
                                value={productSearchText}
                                onChange={(event) => setProductSearchText(event.target.value)}
                            />
                        </div>
                        <div className="fl">
                            <label htmlFor="inventoryAdjustmentProduct">Produto</label>
                            <select
                                id="inventoryAdjustmentProduct"
                                value={productId}
                                onChange={(event) =>
                                    setPicked(options.find((item) => item.id === event.target.value))}
                            >
                                <option value="">
                                    {activeProducts.isPending
                                        ? "Carregando…"
                                        : activeProducts.isError
                                            ? "Não foi possível carregar os produtos"
                                            : options.length === 0
                                                ? "Nenhum produto ativo encontrado"
                                                : "Selecione…"}
                                </option>
                                {options.map((item) => (
                                    <option key={item.id} value={item.id}>
                                        {productLabel(item)}
                                    </option>
                                ))}
                            </select>
                        </div>
                    </>
                )}

                <div className="fl">
                    <label htmlFor="inventoryAdjustmentType">Tipo</label>
                    <select
                        id="inventoryAdjustmentType"
                        value={type}
                        onChange={(event) => changeType(event.target.value as InventoryAdjustmentType)}
                    >
                        {(Object.keys(typeLabels) as InventoryAdjustmentType[]).map((item) => (
                            <option key={item} value={item}>{typeLabels[item]}</option>
                        ))}
                    </select>
                </div>

                <div className="fl">
                    <label htmlFor="inventoryAdjustmentDate">Data</label>
                    <input
                        id="inventoryAdjustmentDate"
                        type="date"
                        value={adjustmentDate}
                        onChange={(event) => setAdjustmentDate(event.target.value)}
                    />
                </div>

                <div className="fl">
                    <label htmlFor="inventoryAdjustmentQuantity">
                        {type === "COUNT" ? "Quantidade contada" : "Quantidade"}
                    </label>
                    <input
                        id="inventoryAdjustmentQuantity"
                        inputMode="decimal"
                        placeholder="0,000"
                        value={quantity}
                        onChange={(event) => setQuantity(event.target.value)}
                    />
                    <InterpretedValue text={quantity} scale={3} maxIntegerDigits={16} />
                </div>

                {type === "INBOUND" ? (
                    <div className="fl">
                        <label htmlFor="inventoryAdjustmentUnitCost">Custo unitário (opcional)</label>
                        <input
                            id="inventoryAdjustmentUnitCost"
                            inputMode="decimal"
                            placeholder="0,0000"
                            value={unitCost}
                            onChange={(event) => setUnitCost(event.target.value)}
                        />
                        <InterpretedValue text={unitCost} scale={4} maxIntegerDigits={15} />
                    </div>
                ) : null}

                <div className="fl full">
                    <label htmlFor="inventoryAdjustmentReason">Motivo</label>
                    <input
                        id="inventoryAdjustmentReason"
                        list="inventoryAdjustmentReasonSuggestions"
                        maxLength={120}
                        value={reason}
                        onChange={(event) => setReason(event.target.value)}
                    />
                    <datalist id="inventoryAdjustmentReasonSuggestions">
                        {INVENTORY_ADJUSTMENT_REASON_SUGGESTIONS.map((item) => (
                            <option key={item} value={item} />
                        ))}
                    </datalist>
                </div>

                <div className="fl full">
                    <label htmlFor="inventoryAdjustmentNote">Observação</label>
                    <input
                        id="inventoryAdjustmentNote"
                        maxLength={500}
                        value={note}
                        onChange={(event) => setNote(event.target.value)}
                    />
                </div>
            </div>

            <p className="help">
                {type === "COUNT"
                    ? "Informe a quantidade física contada na data. A diferença em relação ao saldo é calculada pelo sistema."
                    : type === "INBOUND"
                        ? "Em branco, a entrada usa o custo médio vigente na data, quando existir. Sem custo médio anterior, informe o custo unitário."
                        : "Informe a quantidade positiva que saiu do estoque. O sistema registra a baixa e não aceita saldo negativo no histórico."}
            </p>
            <p className="help">
                Saldo e custo vigentes na data serão exibidos aqui quando o Kardex estiver publicado.
            </p>

            {error ? <div className="warnbar" role="alert">{error}</div> : null}

            <div className="actions">
                <button type="button" className="btn sec" disabled={save.isPending} onClick={onClose}>
                    Cancelar
                </button>
                <button type="button" className="btn" disabled={save.isPending} onClick={submit}>
                    {save.isPending ? "Salvando…" : "Registrar ajuste"}
                </button>
            </div>
        </Modal>
    )
}

/** Mostra como o texto digitado será enviado (ex.: "1.500" = 1.500,00), sem converter para número. */
function InterpretedValue({
    text,
    scale,
    maxIntegerDigits,
}: {
    text: string
    scale: number
    maxIntegerDigits: number
}) {
    if (!text.trim()) return null
    const parsed = parseInventoryDecimalInput(text, scale, maxIntegerDigits)

    return (
        <div className="sub" aria-live="polite">
            {parsed === null ? "Valor inválido" : `Será registrado: ${formatPreciseDecimal(parsed)}`}
        </div>
    )
}
