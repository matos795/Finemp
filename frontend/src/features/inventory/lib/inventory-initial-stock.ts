import { parseInventoryDecimalInput } from "./inventory-adjustment-form.ts"
import type { InventoryInitialStock } from "../types/inventory-product.types.ts"

export interface InventoryInitialStockForm {
    quantity: string
    unitCost: string
    date: string
}

/**
 * Bloco opcional "Saldo inicial" do cadastro (#744). Vazio (quantidade e custo
 * em branco) = só o produto. Preenchido = o backend cria o produto e a primeira
 * entrada na mesma transação; aqui só se valida o formato óbvio.
 */
export function buildInventoryInitialStock(
    form: InventoryInitialStockForm,
): { ok: true; value: InventoryInitialStock | null } | { ok: false; message: string } {
    if (!form.quantity.trim() && !form.unitCost.trim()) {
        return { ok: true, value: null }
    }

    const quantity = parseInventoryDecimalInput(form.quantity, 3, 16)
    if (quantity === null || !/[1-9]/.test(quantity)) {
        return { ok: false, message: "Saldo inicial: informe a quantidade maior que zero (até três casas decimais)." }
    }

    const unitCost = parseInventoryDecimalInput(form.unitCost, 4, 15)
    if (unitCost === null || !/[1-9]/.test(unitCost)) {
        return { ok: false, message: "Saldo inicial: informe o custo unitário maior que zero (até quatro casas decimais)." }
    }

    if (!/^\d{4}-\d{2}-\d{2}$/.test(form.date)) {
        return { ok: false, message: "Saldo inicial: informe a data." }
    }

    return { ok: true, value: { quantity, unitCost, date: form.date } }
}
