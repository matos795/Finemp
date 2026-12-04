import { parseMoneyInput } from "../../../lib/formatters/money-input.ts"
import type {
    Asset,
    AssetDisposalReason,
    AssetDisposalRequest,
} from "../types/asset.types.ts"

/**
 * Motivos de baixa da referência homologada (salvarBaixaBem). Só venda e troca
 * têm valor recebido e comprador; nos demais o valor é zero.
 */
export const assetDisposalReasonOptions: ReadonlyArray<{
    value: AssetDisposalReason
    label: string
    hasConsideration: boolean
}> = [
    { value: "SALE", label: "Venda", hasConsideration: true },
    { value: "TRADE_IN", label: "Troca na compra de outro bem", hasConsideration: true },
    { value: "SCRAP", label: "Sucata / descarte", hasConsideration: false },
    { value: "LOSS", label: "Perda, furto ou roubo", hasConsideration: false },
    { value: "DONATION", label: "Doação", hasConsideration: false },
]

export const assetDisposalReasonLabel = Object.fromEntries(
    assetDisposalReasonOptions.map((option) => [option.value, option.label]),
) as Record<AssetDisposalReason, string>

export function reasonHasConsideration(reason: AssetDisposalReason): boolean {
    return assetDisposalReasonOptions.some(
        (option) => option.value === reason && option.hasConsideration,
    )
}

export interface AssetDisposalForm {
    disposalDate: string
    reason: AssetDisposalReason
    amount: string
    buyerPartnerId: string
}

export type AssetDisposalBuildResult =
    | { ok: true; request: AssetDisposalRequest }
    | { ok: false; error: string }

/** Valida o formulário e monta o comando, sem Number: o valor vai como decimal exato. */
export function buildAssetDisposalRequest(
    asset: Pick<Asset, "acquisitionDate" | "version">,
    form: AssetDisposalForm,
): AssetDisposalBuildResult {
    if (!form.disposalDate) {
        return { ok: false, error: "Informe a data da baixa." }
    }
    // Datas ISO (AAAA-MM-DD) comparam corretamente como texto.
    if (form.disposalDate < asset.acquisitionDate) {
        return { ok: false, error: "A data da baixa não pode ser anterior à aquisição." }
    }

    if (!reasonHasConsideration(form.reason)) {
        return {
            ok: true,
            request: {
                expectedVersion: asset.version,
                disposalDate: form.disposalDate,
                reason: form.reason,
                amount: null,
                buyerPartnerId: null,
            },
        }
    }

    const amount = parseMoneyInput(form.amount)
    if (amount === null || !/[1-9]/.test(amount)) {
        return { ok: false, error: "Informe o valor recebido (maior que zero)." }
    }

    return {
        ok: true,
        request: {
            expectedVersion: asset.version,
            disposalDate: form.disposalDate,
            reason: form.reason,
            amount: amount.includes(".") ? amount.padEnd(amount.indexOf(".") + 3, "0") : amount + ".00",
            buyerPartnerId: form.buyerPartnerId || null,
        },
    }
}

export function assetDisposalErrorMessage(
    code: string | undefined,
    status: number | undefined,
): string {
    if (code === "ASSET_ALREADY_DISPOSED") return "Este bem já foi baixado. Atualize a lista."
    if (code === "ASSET_NOT_DISPOSED") return "Este bem não está baixado. Atualize a lista."
    if (status === 409) return "O bem foi alterado por outro usuário. Feche e abra novamente."
    if (status === 403) return "Seu acesso não permite baixar ou reverter bens."
    if (status === 404) return "Bem ou comprador não encontrado nesta empresa."
    if (status === 400) return "Confira data, motivo e valor da baixa."
    return "Não foi possível concluir a operação."
}
