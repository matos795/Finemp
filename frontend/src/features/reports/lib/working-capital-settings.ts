import type {
    InventoryDaysSource,
    WorkingCapitalSettings,
    WorkingCapitalSettingsUpdate,
} from "../types/working-capital-cycle.types.ts"

/** Mesmo teto aceito pelo backend (0..3650 dias inteiros). */
export const MAX_INVENTORY_DAYS = 3650

export type InventoryDaysInput = { ok: true; value: number | null } | { ok: false }

/**
 * Interpreta o campo de PME da empresa. Vazio = não configurado (nunca vira zero);
 * só aceita inteiro sem casas decimais, para não truncar silenciosamente.
 */
export function parseInventoryDaysInput(text: string): InventoryDaysInput {
    const trimmed = text.trim()
    if (!trimmed) return { ok: true, value: null }
    if (!/^(0|[1-9]\d{0,3})$/.test(trimmed)) return { ok: false }
    const value = Number(trimmed)
    return value <= MAX_INVENTORY_DAYS ? { ok: true, value } : { ok: false }
}

/** A configuração é substituída por inteiro: preserva o estoque informado já salvo. */
export function buildInventoryDaysUpdate(
    current: WorkingCapitalSettings,
    inventoryDays: number | null,
): WorkingCapitalSettingsUpdate {
    return {
        inventoryDays,
        informedInventoryAmount: current.informedInventoryAmount,
        expectedVersion: current.version,
    }
}

export function inventoryDaysSourceLabel(source: InventoryDaysSource): string {
    switch (source) {
        case "REQUEST":
            return "Simulação desta consulta"
        case "SETTINGS":
            return "Configurado para a empresa"
        case "NONE":
            return "Não configurado"
    }
}
