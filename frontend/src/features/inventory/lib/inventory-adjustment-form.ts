import { ApiError } from "../../../lib/api/api-client.ts"
import type {
    InventoryAdjustmentRequest,
    InventoryAdjustmentType,
} from "../types/inventory-adjustment.types.ts"

export interface InventoryAdjustmentForm {
    productId: string
    type: InventoryAdjustmentType
    adjustmentDate: string
    /** Quantidade contada (COUNT) ou quantidade positiva movimentada (INBOUND/OUTBOUND). */
    quantity: string
    unitCost: string
    reason: string
    note: string
}

/**
 * Sugestões de UX da referência homologada. O contrato #741 persiste `reason`
 * como texto livre: estas opções não são enum nem regra de negócio.
 */
export const INVENTORY_ADJUSTMENT_REASON_SUGGESTIONS = [
    "Inventário",
    "Perda/Avaria",
    "Uso interno",
    "Bonificação",
    "Devolução",
    "Saldo inicial",
    "Outro",
] as const

/**
 * Texto decimal exato a partir do padrão brasileiro, sem converter para número.
 * Mesma convenção de parseMoneyInput: vírgula é a casa decimal; sem vírgula,
 * pontos em grupos de três são milhar ("1.500" = 1500), exceto com zero à
 * esquerda ("0.125" = 0,125). `maxIntegerDigits` espelha a precisão da coluna
 * NUMERIC do backend, para não transformar estouro em erro de conflito.
 */
export function parseInventoryDecimalInput(
    input: string,
    scale: number,
    maxIntegerDigits: number,
): string | null {
    let text = input.trim().replace(/\s/g, "")

    if (text.includes(",")) {
        if (!/^\d{1,3}(\.\d{3})*,\d*$|^\d+,\d*$/.test(text)) return null
        text = text.replace(/\./g, "").replace(",", ".")
    } else if (/^[1-9]\d{0,2}(\.\d{3})+$/.test(text)) {
        text = text.replace(/\./g, "")
    }

    const match = new RegExp(`^(\\d+)(?:\\.(\\d{1,${scale}}))?$`).exec(text)
    if (!match) return null

    const [, integer, fraction] = match
    if (integer.replace(/^0+(?=\d)/, "").length > maxIntegerDigits) return null

    return fraction ? `${integer}.${fraction}` : integer
}

/** NUMERIC(19,3) e NUMERIC(19,4) de inventory_adjustments (V73). */
const QUANTITY_INTEGER_DIGITS = 16
const UNIT_COST_INTEGER_DIGITS = 15

function isZero(text: string) {
    return !/[1-9]/.test(text)
}

type BuildResult =
    | { ok: true; request: InventoryAdjustmentRequest }
    | { ok: false; message: string }

/**
 * Monta o corpo do POST /inventory/adjustments (#741).
 *
 * Só valida o formato óbvio. Delta do inventário, custo médio, saldo histórico
 * e bloqueio de produto inativo continuam decididos pelo backend.
 */
export function buildInventoryAdjustmentRequest(
    form: InventoryAdjustmentForm,
): BuildResult {
    if (!form.productId) {
        return { ok: false, message: "Escolha o produto." }
    }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(form.adjustmentDate)) {
        return { ok: false, message: "Informe a data do ajuste." }
    }

    const quantity = parseInventoryDecimalInput(form.quantity, 3, QUANTITY_INTEGER_DIGITS)
    if (quantity === null) {
        return {
            ok: false,
            message: form.type === "COUNT"
                ? "Confira a quantidade contada (até três casas decimais)."
                : "Confira a quantidade (até três casas decimais).",
        }
    }
    if (form.type !== "COUNT" && isZero(quantity)) {
        return { ok: false, message: "A quantidade precisa ser maior que zero." }
    }

    let unitCost: string | null = null
    if (form.type === "INBOUND" && form.unitCost.trim()) {
        unitCost = parseInventoryDecimalInput(form.unitCost, 4, UNIT_COST_INTEGER_DIGITS)
        if (unitCost === null || isZero(unitCost)) {
            return {
                ok: false,
                message: "Confira o custo unitário (maior que zero, até quatro casas decimais) ou deixe em branco.",
            }
        }
    }

    const reason = form.reason.trim()
    if (reason.length < 2 || reason.length > 120) {
        return { ok: false, message: "Informe o motivo (de 2 a 120 caracteres)." }
    }

    const note = form.note.trim()
    if (note.length > 500) {
        return { ok: false, message: "A observação aceita até 500 caracteres." }
    }

    return {
        ok: true,
        request: {
            productId: form.productId,
            type: form.type,
            adjustmentDate: form.adjustmentDate,
            quantity: form.type === "COUNT" ? null : quantity,
            countedQuantity: form.type === "COUNT" ? quantity : null,
            unitCost,
            reason,
            note: note || null,
            expectedVersion: null,
        },
    }
}

/** Mensagens úteis para os códigos publicados pelo InventoryAdjustmentExceptionHandler. */
export function inventoryAdjustmentErrorMessage(error: unknown): string {
    if (!(error instanceof ApiError)) {
        return "Não foi possível registrar o ajuste. Tente novamente."
    }

    switch (error.code) {
        case "INVENTORY_NEGATIVE_HISTORY":
            return "O movimento deixaria o saldo negativo em alguma data do histórico do produto. Confira a data e a quantidade."
        case "INVENTORY_COST_HISTORY_INVALID":
            return "O movimento deixaria uma entrada sem custo médio anterior válido. Informe o custo unitário ou revise a data."
        case "INVENTORY_ADJUSTMENT_INACTIVE_PRODUCT":
            return "O produto está inativo e não aceita novos ajustes."
    }

    switch (error.status) {
        case 400:
            return "Confira os campos do ajuste. Entrada sem custo unitário só é aceita quando o produto já tem custo médio vigente na data."
        case 403:
            return "Seu acesso não permite registrar ajustes de estoque nesta empresa."
        case 404:
            return "O produto não foi encontrado nesta empresa. Atualize a lista e tente novamente."
        case 409:
            return "O ajuste conflitou com uma alteração simultânea. Tente novamente."
        default:
            return "Não foi possível registrar o ajuste. Tente novamente."
    }
}

/** Consultas afetadas por um novo ajuste, sempre limitadas à Company atual. */
export function inventoryAdjustmentInvalidationKeys(companyId: string) {
    return [
        ["inventory-products", companyId],
        ["inventory-adjustments", companyId],
    ] as const
}
