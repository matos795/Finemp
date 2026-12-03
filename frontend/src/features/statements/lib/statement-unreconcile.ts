import {
    apiErrorCode,
    apiErrorStatus,
} from "../../../lib/api/api-errors"

/** Texto da confirmação de Desconciliar (#698): o vínculo sai, a baixa fica. */
export const UNRECONCILE_CONFIRMATION =
    "O movimento do extrato volta para Pendentes e deixa de estar ligado ao lançamento. " +
    "O lançamento e a baixa continuam exatamente como estão: nada é estornado e os saldos não mudam. " +
    "Se a baixa estiver errada, desfaça-a em Lançamentos."

export function describeUnreconcileError(error: unknown) {
    const code = apiErrorCode(error)

    if (code === "FINANCIAL_PERIOD_CLOSED") {
        return "O mês do movimento ou da baixa está fechado. Nada foi alterado."
    }

    if (code === "STALE_VERSION" || code === "INVALID_STATE") {
        return "O movimento já não está conciliado com este lançamento ou foi alterado. A lista foi atualizada."
    }

    switch (apiErrorStatus(error)) {
        case 403:
            return "Você não tem permissão para alterar extratos nesta empresa."
        case 404:
            return "O movimento não existe mais, ou desconciliar não está disponível neste ambiente."
        case 409:
            return "Não foi possível desconciliar por conflito de estado. A lista foi atualizada."
        case 429:
            return "Muitas operações ao mesmo tempo. Tente de novo em instantes."
        default:
            return "Não foi possível desconciliar o movimento."
    }
}
