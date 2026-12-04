import { ApiError } from "../../../lib/api/api-client.ts"
import type {
    ContractAdjustmentRequest,
    EconomicIndexType,
} from "../types/contract.types.ts"

export const economicIndexOptions: { value: EconomicIndexType | ""; label: string }[] = [
    { value: "", label: "Sem índice (percentual digitado)" },
    { value: "IPCA", label: "IPCA" },
    { value: "IGP_M", label: "IGP-M" },
    { value: "INPC", label: "INPC" },
    { value: "INCC", label: "INCC" },
    { value: "IGP_DI", label: "IGP-DI" },
]

const PERCENT = /^-?(\d{1,3})(?:[.,](\d{1,4}))?$/

/**
 * Percentual em texto decimal exato (#810): sem Number/float. Aceita vírgula;
 * até 4 casas; |pct| ≤ 100. Retorna null quando inválido.
 */
export function buildContractAdjustmentRequest(
    percentText: string,
    negativeConfirmed: boolean,
    indexType: EconomicIndexType | "",
    expectedVersion: number,
): ContractAdjustmentRequest | null {
    const text = percentText.trim()
    const match = PERCENT.exec(text)
    if (!match) return null

    const integer = match[1].replace(/^0+(?=\d)/, "")
    const fraction = match[2] ?? ""
    const overHundred =
        integer.length > 3 ||
        (integer.length === 3 && (integer > "100" || (integer === "100" && /[1-9]/.test(fraction))))
    if (overHundred) return null

    const negative = text.startsWith("-")
    const percent = `${negative ? "-" : ""}${integer}${fraction ? `.${fraction}` : ""}`

    return {
        percent,
        negativeConfirmed,
        indexType: indexType || null,
        expectedVersion,
    }
}

export function contractAdjustmentErrorMessage(caught: unknown): string {
    if (caught instanceof ApiError) {
        if (caught.status === 409) {
            return "O contrato foi alterado por outro usuário. Feche e abra novamente."
        }
        if (caught.status === 403) return "Seu acesso não permite reajustar contratos."
        if (caught.status === 400) return "Confira o percentual do reajuste."
    }
    return "Não foi possível aplicar o reajuste."
}
