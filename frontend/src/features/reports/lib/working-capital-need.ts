import { parseMoneyInput } from "../../../lib/formatters/money-input.ts"
import type {
    WorkingCapitalSettings,
    WorkingCapitalSettingsUpdate,
} from "../types/working-capital-cycle.types.ts"
import type { InventorySource } from "../types/working-capital-need.types.ts"

export type FleurietTone = "b-ok" | "b-gold" | "b-bad"

export interface FleurietDescription {
    label: string
    tone: FleurietTone
    description: string
    /** Sinais de CDG, NCG e T que definem o tipo. */
    signs: [string, string, string]
}

/** Textos e classificação do modelo Fleuriet exatamente como na referência executável. */
export const FLEURIET_TYPES: Record<number, FleurietDescription> = {
    1: { label: "Excelente", tone: "b-ok", signs: ["+", "−", "+"], description: "Os fornecedores financiam a operação e ainda sobra caixa. Situação muito confortável." },
    2: { label: "Sólida", tone: "b-ok", signs: ["+", "+", "+"], description: "O giro é financiado com recursos próprios e de longo prazo, e sobra caixa. É a situação ideal para a maioria das empresas." },
    3: { label: "Insatisfatória", tone: "b-gold", signs: ["+", "+", "−"], description: "Os recursos de longo prazo não cobrem toda a necessidade de giro: a diferença está sendo coberta com dívida de curto prazo." },
    4: { label: "Péssima", tone: "b-bad", signs: ["−", "+", "−"], description: "Faltam recursos de longo prazo e o giro depende de empréstimos de curto prazo. Risco alto de falta de caixa." },
    5: { label: "Muito ruim", tone: "b-bad", signs: ["−", "−", "−"], description: "Mesmo com os fornecedores financiando a operação, a empresa depende de dívida de curto prazo." },
    6: { label: "Alto risco", tone: "b-gold", signs: ["−", "−", "+"], description: "Há caixa, mas ele vem de fornecedores e de dívida de curto prazo, não de lucro acumulado. A folga pode desaparecer rápido." },
}

export const BASE_MONTH_OPTIONS: ReadonlyArray<readonly [number, string]> = [
    [1, "Último mês"],
    [3, "Últimos 3 meses"],
    [6, "Últimos 6 meses"],
    [12, "Últimos 12 meses"],
]

export function fleurietType(type: number | null): FleurietDescription | null {
    return type === null ? null : FLEURIET_TYPES[type] ?? null
}

export function unavailableReasonLabel(reason: string | null): string | null {
    if (reason === null) return null
    if (reason === "DEBT_AGREEMENTS_WITHOUT_PAYMENT_STATUS") {
        return "Saldo de tesouraria, CDG e tipo Fleuriet indisponíveis: a empresa tem dívidas cadastradas em Endividamento, e as parcelas ainda não registram pagamento. Sem isso não é possível saber o que vence nos próximos 12 meses."
    }
    return "Parte do relatório está indisponível."
}

/** Texto da linha de estoque; os números já vêm formatados de quem chama. */
export function inventorySourceLabel(
    source: InventorySource,
    inventoryDays: number | null,
    dailyPurchasesText: string,
): string {
    switch (source) {
        case "INFORMED":
            return "valor informado"
        case "ESTIMATED":
            return `estimado: ${inventoryDays ?? 0} dias × compras diárias de ${dailyPurchasesText}`
        case "NONE":
            return "não informado"
    }
}

export type InformedInventoryInput = { ok: true; value: string | null } | { ok: false }

/** Vazio = não informado (estima pelo PME). Zero não significa "informado" na referência e é recusado. */
export function parseInformedInventoryInput(text: string): InformedInventoryInput {
    if (!text.trim()) return { ok: true, value: null }
    const parsed = parseMoneyInput(text)
    if (parsed === null || /^0+(\.0+)?$/.test(parsed)) return { ok: false }
    return { ok: true, value: parsed }
}

/** A configuração é substituída inteira: preserva o PME já salvo. */
export function buildInformedInventoryUpdate(
    current: WorkingCapitalSettings,
    informedInventoryAmount: string | null,
): WorkingCapitalSettingsUpdate {
    return {
        inventoryDays: current.inventoryDays,
        informedInventoryAmount,
        expectedVersion: current.version,
    }
}

const zeroDecimal = /^-?0+(?:\.0+)?$/

/** Valor exato da API é zero (sem converter para Number). */
export function isZeroDecimal(value: string): boolean {
    return zeroDecimal.test(value.trim())
}

/** Só troca o sinal para exibir deduções como "(−)", como a referência; nenhuma conta. */
export function negateDecimal(value: string): string {
    const text = value.trim()
    if (isZeroDecimal(text)) return text.replace(/^-/, "")
    return text.startsWith("-") ? text.slice(1) : `-${text}`
}
