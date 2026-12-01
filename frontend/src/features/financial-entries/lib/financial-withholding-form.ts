import type {
    FinancialWithholding,
    FinancialWithholdingValues,
    WithholdingTreatment,
} from "../types/financial-withholding.types"

export interface FinancialWithholdingForm {
    taxCode: string
    treatment: WithholdingTreatment
    amount: string
    documentReference: string
}

export const emptyFinancialWithholdingForm: FinancialWithholdingForm = {
    taxCode: "",
    treatment: "PAYABLE",
    amount: "",
    documentReference: "",
}

export type ParsedWithholdingAmount =
    | { ok: true, value: string }
    | { ok: false, message: string }

/**
 * Retenção aceita zero porque o domínio persistido aceita zero.
 * Mantém dinheiro como texto exato e nunca converte para Number.
 */
export function parseWithholdingAmount(input: string): ParsedWithholdingAmount {
    let text = input
        .trim()
        .replace(/R\$\s?/, "")
        .replace(/\s/g, "")

    if (text.includes(",")) {
        text = text.replace(/\./g, "").replace(",", ".")
    } else if (/^\d{1,3}(\.\d{3})+$/.test(text)) {
        text = text.replace(/\./g, "")
    }

    const match = /^(\d+)(?:\.(\d+))?$/.exec(text)
    if (!match) {
        return { ok: false, message: "Valor inválido. Use 0,00 ou 1.234,56." }
    }

    const rawInteger = match[1]
    const fraction = match[2] ?? ""
    if (fraction.length > 2) {
        return { ok: false, message: "Use no máximo duas casas decimais." }
    }

    const integer = rawInteger.replace(/^0+(?=\d)/, "")
    if (integer.length > 17) {
        return { ok: false, message: "Valor muito alto." }
    }

    const value = fraction ? `${integer}.${fraction}` : integer
    return { ok: true, value: value || "0" }
}

export function withholdingFormFrom(
    withholding: FinancialWithholding,
): FinancialWithholdingForm {
    return {
        taxCode: withholding.values.taxCode,
        treatment: withholding.values.treatment,
        amount: withholding.values.amount.replace(".", ","),
        documentReference: withholding.values.documentReference,
    }
}

export function validateWithholdingForm(
    form: FinancialWithholdingForm,
): Record<string, string> {
    const errors: Record<string, string> = {}
    const taxCode = form.taxCode.trim()

    if (!taxCode || taxCode.length > 40) {
        errors.taxCode = "Informe um código de tributo com até 40 caracteres."
    }

    const amount = parseWithholdingAmount(form.amount)
    if (!amount.ok) errors.amount = amount.message

    if (form.documentReference.length > 255) {
        errors.documentReference = "Use no máximo 255 caracteres."
    }

    return errors
}

export function toWithholdingValues(
    form: FinancialWithholdingForm,
): FinancialWithholdingValues {
    const amount = parseWithholdingAmount(form.amount)
    if (!amount.ok) throw new Error(amount.message)

    return {
        taxCode: form.taxCode.trim(),
        treatment: form.treatment,
        amount: amount.value,
        documentReference: form.documentReference.trim(),
    }
}
